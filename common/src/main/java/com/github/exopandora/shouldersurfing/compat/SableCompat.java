package com.github.exopandora.shouldersurfing.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.CameraType;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Compatibility shim for Sable (the physics sub-level library used by Create Aeronautics).
 * <p>
 * Sable adds two {@link CameraType} enum constants at runtime ({@code SUB_LEVEL_VIEW} and
 * {@code SUB_LEVEL_VIEW_UNLOCKED}) and drives them through vanilla {@code Minecraft#handleKeybinds}.
 * Shoulder Surfing consumes the perspective key before vanilla sees it, so Sable's own hooks never
 * run. This shim lets Shoulder Surfing keep ownership of its perspective cycle while splicing the
 * two contraption views in when seated on a sub-level, and replicates the small bit of state Sable
 * would normally set on entry (look orientation for the unlocked view, the on-screen label, and the
 * zoom reset). Everything is reflection / enum-name based so the jar keeps no compile-time
 * dependency on Sable.
 */
public final class SableCompat
{
	private static final String SABLE_CLASS = "dev.ryanhcode.sable.Sable";

	private static Boolean present;
	private static CameraType subLevelView;
	private static CameraType subLevelViewUnlocked;
	private static Object helper;                 // dev.ryanhcode.sable.ActiveSableCompanion (Sable.HELPER)
	private static Method getVehicleSubLevel;     // ActiveSableCompanion#getVehicleSubLevel(Entity) -> SubLevel
	private static Method logicalPose;            // SubLevel#logicalPose() -> Pose3d
	private static Method transformNormal;        // Pose3d#transformNormal(Vec3) -> Vec3
	private static Method setZoomAmount;          // CameraZoomExtension#sable$setZoomAmount(float)

	private SableCompat()
	{
	}

	public static boolean isLoaded()
	{
		if(present == null)
		{
			present = resolve();
		}

		return present;
	}

	private static boolean resolve()
	{
		try
		{
			subLevelView = CameraType.valueOf("SUB_LEVEL_VIEW");
			subLevelViewUnlocked = CameraType.valueOf("SUB_LEVEL_VIEW_UNLOCKED");

			Class<?> sable = Class.forName(SABLE_CLASS);
			Field helperField = sable.getField("HELPER");
			helper = helperField.get(null);
			getVehicleSubLevel = helper.getClass().getMethod("getVehicleSubLevel", Entity.class);
			return true;
		}
		catch(Throwable t)
		{
			return false;
		}
	}

	public static CameraType subLevelView()
	{
		return subLevelView;
	}

	public static CameraType subLevelViewUnlocked()
	{
		return subLevelViewUnlocked;
	}

	public static boolean isSableCameraType(CameraType cameraType)
	{
		return isLoaded() && (cameraType == subLevelView || cameraType == subLevelViewUnlocked);
	}

	/**
	 * @return the Sable sub-level the entity is riding, or {@code null} if Sable is absent or the
	 *         entity is not seated on a contraption.
	 */
	private static Object vehicleSubLevel(Entity entity)
	{
		if(!isLoaded() || entity == null)
		{
			return null;
		}

		try
		{
			return getVehicleSubLevel.invoke(helper, entity);
		}
		catch(Throwable t)
		{
			return null;
		}
	}

	public static boolean isRidingSubLevel(Entity entity)
	{
		return vehicleSubLevel(entity) != null;
	}

	/**
	 * Replicates the per-entry state Sable normally applies in {@code Minecraft#handleKeybinds}:
	 * the zoom reset, the look re-orientation for the unlocked view, and the status label. All
	 * best-effort - any reflection failure is swallowed so it can never crash the perspective
	 * toggle.
	 */
	public static void applyEnterEffects(Minecraft minecraft, CameraType cameraType)
	{
		if(!isLoaded())
		{
			return;
		}

		LocalPlayer player = minecraft.player;

		if(player == null)
		{
			return;
		}

		if(cameraType == subLevelView)
		{
			player.displayClientMessage(Component.translatable("camera_type.sub_level_view").withColor(0xffaaaaaa), true);
		}
		else if(cameraType == subLevelViewUnlocked)
		{
			resetZoom(minecraft);
			orientLookToSubLevel(minecraft, player);
			player.displayClientMessage(Component.translatable("camera_type.sub_level_view_unlocked").withColor(0xffaaaaaa), true);
		}
	}

	private static void orientLookToSubLevel(Minecraft minecraft, LocalPlayer player)
	{
		Object subLevel = vehicleSubLevel(minecraft.getCameraEntity());

		if(subLevel == null)
		{
			return;
		}

		try
		{
			if(logicalPose == null)
			{
				logicalPose = subLevel.getClass().getMethod("logicalPose");
			}

			Object pose = logicalPose.invoke(subLevel);

			if(transformNormal == null)
			{
				transformNormal = pose.getClass().getMethod("transformNormal", Vec3.class);
			}

			Vec3 globalLookDir = (Vec3) transformNormal.invoke(pose, player.getLookAngle());
			player.lookAt(EntityAnchorArgument.Anchor.FEET, player.position().add(globalLookDir));
		}
		catch(Throwable t)
		{
			// best-effort; leave the look angle as-is
		}
	}

	private static void resetZoom(Minecraft minecraft)
	{
		try
		{
			Object camera = minecraft.gameRenderer.getMainCamera();

			if(setZoomAmount == null)
			{
				setZoomAmount = camera.getClass().getMethod("sable$setZoomAmount", float.class);
			}

			setZoomAmount.invoke(camera, 0.0F);
		}
		catch(Throwable t)
		{
			// best-effort; zoom stays where it was
		}
	}
}
