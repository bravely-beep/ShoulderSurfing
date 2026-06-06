package com.github.exopandora.shouldersurfing.compat;

import net.minecraft.core.Position;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Projects a hit location that Sable produced in a sub-level's plot/logical coordinate space back
 * into rendered world space.
 * <p>
 * Sable (used by Create Aeronautics) overwrites {@code BlockGetter#clip} so that a ray crossing a
 * physics contraption is traced inside the sub-level's own coordinate space; the returned
 * {@code BlockHitResult#getLocation()} is therefore in that plot space, not where the contraption
 * is drawn. Shoulder Surfing turns the player toward that location when interacting, which sends
 * the player to face the contraption's logical coordinates instead of the block it can see. This
 * mirrors Sable's own renderer ({@code getContaining(level, plotPos)} ->
 * {@code subLevel.renderPose().transformPosition(plotPos)}) to recover the visible position.
 * <p>
 * Reflection only - no compile-time dependency on Sable.
 */
public final class SableLevelProjection
{
	private static Boolean present;
	private static Object helper;            // dev.ryanhcode.sable.ActiveSableCompanion (Sable.HELPER)
	private static Method getContaining;     // getContaining(Level, Position) -> SubLevel (Vec3 is a Position)
	private static Method renderPose;        // ClientSubLevel#renderPose() -> Pose3dc
	private static Method transformPosition; // Pose3dc#transformPosition(Vec3) -> Vec3

	private SableLevelProjection()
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
			Class<?> sable = Class.forName("dev.ryanhcode.sable.Sable");
			Field helperField = sable.getField("HELPER");
			helper = helperField.get(null);
			getContaining = helper.getClass().getMethod("getContaining", Level.class, Position.class);
			return true;
		}
		catch(Throwable t)
		{
			return false;
		}
	}

	/**
	 * @return if {@code pos} lies within a Sable sub-level's plot space, the corresponding rendered
	 *         world position; otherwise {@code pos} unchanged. Any failure returns {@code pos}, so
	 *         this is safe to call unconditionally.
	 */
	public static Vec3 toRenderedWorld(Level level, Vec3 pos)
	{
		if(!isLoaded() || level == null || pos == null)
		{
			return pos;
		}

		try
		{
			Object subLevel = getContaining.invoke(helper, level, pos);

			if(subLevel == null)
			{
				return pos;
			}

			if(renderPose == null)
			{
				renderPose = subLevel.getClass().getMethod("renderPose");
			}

			Object pose = renderPose.invoke(subLevel);

			if(transformPosition == null)
			{
				transformPosition = pose.getClass().getMethod("transformPosition", Vec3.class);
			}

			Object world = transformPosition.invoke(pose, pos);
			return world instanceof Vec3 vec ? vec : pos;
		}
		catch(Throwable t)
		{
			return pos;
		}
	}
}
