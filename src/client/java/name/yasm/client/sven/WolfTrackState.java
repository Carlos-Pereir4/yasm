package name.yasm.client.sven;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Per-entity tracking state for a nearby {@code Wolf}: role classification,
 * per-tick kinematics, and rolling behavioral signal windows.
 */
public final class WolfTrackState {
	public enum Role {
		UNKNOWN,
		BOSS,
		CHIEF,
		OTHER_PLAYER,
		NON_SLAYER
	}

	private Role role = Role.UNKNOWN;
	private boolean ownedByPlayer = false;
	private ChiefType chiefType = null;
	private boolean downed = false;
	private String lastLabel = "";
	private int ticksTracked = 0;
	private long lastSeenTick = 0L;

	private double lastX;
	private double lastY;
	private double lastZ;
	private double lastDx;
	private double lastDy;
	private double lastDz;
	private double lastDist3DSqr;
	private double lastPlayerDist;
	private double lastAwayDelta;
	private double lastHorizSpeed;
	private boolean hasPreviousPos;

	private final Deque<Long> fastSpeedSampleTicks = new ArrayDeque<>();
	private final Deque<Long> rangerJumpSampleTicks = new ArrayDeque<>();

	public void markSeen(long currentTick, String combinedLabel) {
		this.lastSeenTick = currentTick;
		this.lastLabel = combinedLabel;
		this.ticksTracked++;
	}

	public void updateKinematics(double x, double y, double z, double playerDist) {
		if (this.hasPreviousPos) {
			this.lastDx = x - this.lastX;
			this.lastDy = y - this.lastY;
			this.lastDz = z - this.lastZ;
			this.lastHorizSpeed = Math.hypot(this.lastDx, this.lastDz);
			this.lastDist3DSqr = this.lastDx * this.lastDx + this.lastDy * this.lastDy + this.lastDz * this.lastDz;
			this.lastAwayDelta = playerDist - this.lastPlayerDist;
		}
		this.lastX = x;
		this.lastY = y;
		this.lastZ = z;
		this.lastPlayerDist = playerDist;
		this.hasPreviousPos = true;
	}

	public void pruneSampleWindows(long currentTick, long warriorWindowTicks, long rangerWindowTicks) {
		pruneWindow(this.fastSpeedSampleTicks, currentTick, warriorWindowTicks);
		pruneWindow(this.rangerJumpSampleTicks, currentTick, rangerWindowTicks);
	}

	public void recordFastSpeedSample(long currentTick) {
		this.fastSpeedSampleTicks.addLast(currentTick);
	}

	public void recordRangerJumpSample(long currentTick) {
		this.rangerJumpSampleTicks.addLast(currentTick);
	}

	public int getFastSpeedSampleCount() {
		return this.fastSpeedSampleTicks.size();
	}

	public long getFastSpeedSampleSpan() {
		if (this.fastSpeedSampleTicks.isEmpty()) {
			return 0L;
		}
		return this.fastSpeedSampleTicks.peekLast() - this.fastSpeedSampleTicks.peekFirst();
	}

	public int getRangerJumpSampleCount() {
		return this.rangerJumpSampleTicks.size();
	}

	public void clearSignalWindows() {
		this.fastSpeedSampleTicks.clear();
		this.rangerJumpSampleTicks.clear();
	}

	private static void pruneWindow(Deque<Long> samples, long currentTick, long windowTicks) {
		while (!samples.isEmpty() && (currentTick - samples.peekFirst()) > windowTicks) {
			samples.removeFirst();
		}
	}

	public Role getRole() {
		return this.role;
	}

	public void setRole(Role role) {
		this.role = role;
	}

	public boolean isOwnedByPlayer() {
		return this.ownedByPlayer;
	}

	public void setOwnedByPlayer(boolean ownedByPlayer) {
		this.ownedByPlayer = ownedByPlayer;
	}

	public ChiefType getChiefType() {
		return this.chiefType;
	}

	public void setChiefType(ChiefType chiefType) {
		this.chiefType = chiefType;
	}

	public boolean isDowned() {
		return this.downed;
	}

	public void setDowned(boolean downed) {
		this.downed = downed;
	}

	public String getLastLabel() {
		return this.lastLabel;
	}

	public int getTicksTracked() {
		return this.ticksTracked;
	}

	public long getLastSeenTick() {
		return this.lastSeenTick;
	}

	public boolean hasPreviousPos() {
		return this.hasPreviousPos;
	}

	public double getLastDy() {
		return this.lastDy;
	}

	public double getLastDist3DSqr() {
		return this.lastDist3DSqr;
	}

	public double getLastPlayerDist() {
		return this.lastPlayerDist;
	}

	public double getLastAwayDelta() {
		return this.lastAwayDelta;
	}

	public double getLastHorizSpeed() {
		return this.lastHorizSpeed;
	}
}
