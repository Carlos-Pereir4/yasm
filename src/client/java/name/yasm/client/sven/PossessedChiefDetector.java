package name.yasm.client.sven;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import name.yasm.client.config.YasmConfig;
import name.yasm.client.debug.YasmDebugLogger;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Evaluates Phase 1 boss-float proximity and Phase 2 behavioral tells
 * (Explosive teleport, Warrior speed, Ranger jump-away, Howling orange blocks)
 * to identify the possessed Alpha Chief.
 */
public final class PossessedChiefDetector {
	public enum FightPhase {
		PHASE_1,
		PHASE_2,
		PHASE_3
	}

	public record DetectionResult(int entityId, ChiefType chiefType, String reason) {
	}

	private record OrangeBlockEvent(double x, double y, double z, long tick) {
	}

	// Phase scatter reset detection (all 4 chiefs teleport simultaneously at phase start)
	private static final double SCATTER_JUMP_DIST_SQR = 0.65 * 0.65;
	private static final long PHASE_RESET_COOLDOWN_TICKS = 12L;

	// Phase 1 boss-float detection (boss floats onto the possessed chief)
	private static final double PHASE1_FLOAT_MAX_HORIZ_DIST_SQR = 1.75 * 1.75;
	private static final double PHASE1_FLOAT_VISIBLE_MAX_HORIZ_DIST_SQR = 1.10 * 1.10;
	private static final double PHASE1_FLOAT_MAX_DY = 4.0;
	private static final double PHASE1_FLOAT_MARGIN = 0.75;
	private static final int PHASE1_FLOAT_REQUIRED_TICKS = 2;
	private static final int PHASE1_FLOAT_VISIBLE_REQUIRED_TICKS = 3;
	private static final long PHASE1_FALLBACK_DELAY_TICKS = 20L;

	// Possessed chief detection thresholds (Phase 2, calibrated from live Hypixel fight logs)
	private static final int SPAWN_GRACE_TICKS = 15;
	private static final double EXPLOSIVE_TELEPORT_DIST_SQR = 1.0 * 1.0;

	private static final double WARRIOR_FAST_SPEED_THRESHOLD = 0.31;
	private static final double WARRIOR_MAX_RUN_SPEED = 0.60;
	private static final double WARRIOR_RELATIVE_MULTIPLIER = 1.30;
	private static final double WARRIOR_RELATIVE_MIN_SPEED = 0.28;
	private static final double MIN_MOVING_SPEED = 0.05;
	private static final long WARRIOR_WINDOW_TICKS = 35L;
	private static final int WARRIOR_REQUIRED_FAST_SAMPLES = 6;
	private static final long WARRIOR_MIN_SPAN_TICKS = 12L;

	private static final double RANGER_APPROACH_RANGE = 8.5;
	private static final double RANGER_JUMP_DY = 0.24;
	private static final double RANGER_AWAY_DELTA = 0.22;
	private static final long RANGER_WINDOW_TICKS = 8L;
	private static final int RANGER_REQUIRED_JUMP_SAMPLES = 2;

	private static final double HOWLING_ORANGE_BLOCK_RADIUS_SQR = 9.0 * 9.0;
	private static final int HOWLING_MIN_ORANGE_BLOCKS = 3;
	private static final long ORANGE_EVENT_TTL_TICKS = 25L;
	private static final int MAX_ORANGE_EVENTS = 128;

	private static final Block HOWLING_ORANGE_BLOCK = Blocks.DYED_TERRACOTTA.orange();

	private final Deque<OrangeBlockEvent> recentOrangeBlocks = new ArrayDeque<>();
	private Integer phase1FloatCandidateId = null;
	private int phase1FloatMatchTicks = 0;
	private long phaseResetCooldownUntilTick = 0L;

	public boolean isOnCooldown(long currentTick) {
		return currentTick <= this.phaseResetCooldownUntilTick;
	}

	public void onBlockStateChanged(BlockPos pos, BlockState newState, long currentTick) {
		if (newState != null && newState.getBlock() == HOWLING_ORANGE_BLOCK) {
			this.recentOrangeBlocks.addLast(new OrangeBlockEvent(
					pos.getX() + 0.5,
					pos.getY() + 0.5,
					pos.getZ() + 0.5,
					currentTick
			));
			while (this.recentOrangeBlocks.size() > MAX_ORANGE_EVENTS) {
				this.recentOrangeBlocks.removeFirst();
			}
		}
	}

	public void pruneExpiredOrangeEvents(long currentTick) {
		Iterator<OrangeBlockEvent> it = this.recentOrangeBlocks.iterator();
		while (it.hasNext()) {
			if (currentTick - it.next().tick() > ORANGE_EVENT_TTL_TICKS) {
				it.remove();
			} else {
				break;
			}
		}
	}

	public void clearSignals(Map<Integer, WolfTrackState> trackedWolves) {
		for (WolfTrackState state : trackedWolves.values()) {
			state.clearSignalWindows();
		}
		this.recentOrangeBlocks.clear();
		resetPhase1FloatCandidate();
	}

	public void resetPhase1FloatCandidate() {
		this.phase1FloatCandidateId = null;
		this.phase1FloatMatchTicks = 0;
	}

	public void reset() {
		this.recentOrangeBlocks.clear();
		resetPhase1FloatCandidate();
		this.phaseResetCooldownUntilTick = 0L;
	}

	/**
	 * Updates kinematics for all owned chiefs and returns whether a cardinal scatter-reset occurred.
	 */
	public boolean updateKinematicsAndDetectScatter(
			LocalPlayer player,
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, WolfTrackState> trackedWolves,
			long currentTick
	) {
		int simultaneousJumpCount = 0;

		for (Map.Entry<Integer, Wolf> entry : activeOwnedChiefs.entrySet()) {
			Wolf wolf = entry.getValue();
			WolfTrackState state = trackedWolves.get(entry.getKey());
			if (state == null) {
				continue;
			}

			boolean hadPrev = state.hasPreviousPos();
			state.updateKinematics(wolf.getX(), wolf.getY(), wolf.getZ(), wolf.distanceTo(player));
			if (hadPrev && state.getTicksTracked() > SPAWN_GRACE_TICKS && state.getLastDist3DSqr() >= SCATTER_JUMP_DIST_SQR) {
				simultaneousJumpCount++;
			}
		}

		if (simultaneousJumpCount >= 2) {
			boolean triggeredFresh = currentTick > this.phaseResetCooldownUntilTick;
			if (triggeredFresh) {
				YasmDebugLogger.logWolf("PHASE", String.format(
						"Detected %d-chief scatter reset teleport -> clearing lock & pausing detectors for %d ticks",
						simultaneousJumpCount, PHASE_RESET_COOLDOWN_TICKS
				));
				clearSignals(trackedWolves);
			}
			this.phaseResetCooldownUntilTick = currentTick + PHASE_RESET_COOLDOWN_TICKS;
			return true;
		}
		return false;
	}

	/**
	 * Evaluates Phase 1 boss-float and Phase 2 behavioral tells.
	 * Returns a {@link DetectionResult} when a chief is identified, or {@code null} otherwise.
	 */
	public DetectionResult detectPossessedChief(
			Wolf bossWolf,
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, WolfTrackState> trackedWolves,
			FightPhase fightPhase,
			boolean bossVanished,
			long bossVanishedSinceTick,
			long currentTick,
			YasmConfig config
	) {
		if (fightPhase == FightPhase.PHASE_1) {
			if (config.isDetectPhase1BossFloat() && activeOwnedChiefs.size() >= 2) {
				DetectionResult floatResult = detectPhase1BossFloatChief(bossWolf, activeOwnedChiefs, trackedWolves, bossVanished);
				if (floatResult != null) {
					return floatResult;
				}
			}
			if (isOnCooldown(currentTick) || !bossVanished) {
				return null;
			}
			if (bossVanishedSinceTick <= 0L || (currentTick - bossVanishedSinceTick) < PHASE1_FALLBACK_DELAY_TICKS) {
				return null;
			}
		} else if (fightPhase == FightPhase.PHASE_2) {
			if (isOnCooldown(currentTick) || !bossVanished) {
				resetPhase1FloatCandidate();
				return null;
			}
		} else {
			// Phase 3 has no chief possession
			resetPhase1FloatCandidate();
			return null;
		}

		return detectBehavioralTells(activeOwnedChiefs, trackedWolves, currentTick, config);
	}

	private DetectionResult detectBehavioralTells(
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, WolfTrackState> trackedWolves,
			long currentTick,
			YasmConfig config
	) {
		for (Map.Entry<Integer, Wolf> entry : activeOwnedChiefs.entrySet()) {
			int id = entry.getKey();
			Wolf wolf = entry.getValue();
			WolfTrackState state = trackedWolves.get(id);
			if (state == null || !state.hasPreviousPos() || state.getTicksTracked() <= SPAWN_GRACE_TICKS
					|| state.getChiefType() == null || state.isDowned()) {
				continue;
			}

			state.pruneSampleWindows(currentTick, WARRIOR_WINDOW_TICKS, RANGER_WINDOW_TICKS);

			// 1. Explosive Wolf: single-wolf teleport / large jump
			if (config.isDetectExplosive() && state.getChiefType() == ChiefType.EXPLOSIVE
					&& state.getLastDist3DSqr() >= EXPLOSIVE_TELEPORT_DIST_SQR) {
				double dist3D = Math.sqrt(state.getLastDist3DSqr());
				YasmDebugLogger.logWolf("SIGNAL", String.format("Solo Explosive TP #%d dist3D=%.2f", id, dist3D));
				return new DetectionResult(id, ChiefType.EXPLOSIVE, String.format("solo teleport dist3D=%.2f", dist3D));
			}

			// 2. Ranger Wolf: jumps upward and away when player is nearby
			if (config.isDetectRanger() && state.getChiefType() == ChiefType.RANGER) {
				boolean nearPlayer = state.getLastPlayerDist() <= RANGER_APPROACH_RANGE;
				if (state.getLastDy() >= 0.20) {
					YasmDebugLogger.logWolf("SIGNAL", String.format(
							"Ranger #%d jump sample: dy=%.2f away=%.2f pDist=%.1f",
							id, state.getLastDy(), state.getLastAwayDelta(), state.getLastPlayerDist()
					));
				}
				if (nearPlayer && state.getLastDy() >= RANGER_JUMP_DY && state.getLastAwayDelta() >= RANGER_AWAY_DELTA) {
					state.recordRangerJumpSample(currentTick);
					if (state.getRangerJumpSampleCount() >= RANGER_REQUIRED_JUMP_SAMPLES) {
						return new DetectionResult(
								id,
								ChiefType.RANGER,
								String.format("jump away dy=%.2f away=%.2f pDist=%.1f samples=%d",
										state.getLastDy(), state.getLastAwayDelta(),
										state.getLastPlayerDist(), state.getRangerJumpSampleCount())
						);
					}
				}
			}

			// 3. Howling Wolf: spawns orange terracotta nearby
			if (config.isDetectHowling() && state.getChiefType() == ChiefType.HOWLING) {
				int orangeCount = countRecentOrangeBlocksNear(wolf.getX(), wolf.getY(), wolf.getZ());
				if (orangeCount >= HOWLING_MIN_ORANGE_BLOCKS) {
					return new DetectionResult(
							id,
							ChiefType.HOWLING,
							String.format("%d orange blocks near howling", orangeCount)
					);
				}
			}

			// 4. Warrior Wolf: sustained faster horizontal speed (rolling window handles packet gaps)
			if (config.isDetectWarrior() && state.getChiefType() == ChiefType.WARRIOR
					&& state.getLastHorizSpeed() >= MIN_MOVING_SPEED
					&& state.getLastHorizSpeed() <= WARRIOR_MAX_RUN_SPEED) {
				double baselineSpeed = computeOtherChiefsBaselineSpeed(id, activeOwnedChiefs, trackedWolves);
				boolean isFastSample = baselineSpeed > 0.0
						? (state.getLastHorizSpeed() >= baselineSpeed * WARRIOR_RELATIVE_MULTIPLIER
								&& state.getLastHorizSpeed() >= WARRIOR_RELATIVE_MIN_SPEED)
						: (state.getLastHorizSpeed() >= WARRIOR_FAST_SPEED_THRESHOLD);

				if (isFastSample) {
					state.recordFastSpeedSample(currentTick);
					long span = state.getFastSpeedSampleSpan();
					YasmDebugLogger.logWolf("SIGNAL", String.format(
							"Warrior #%d fast sample: spd=%.2f baseline=%.2f count=%d span=%d",
							id, state.getLastHorizSpeed(), baselineSpeed, state.getFastSpeedSampleCount(), span
					));
					if (state.getFastSpeedSampleCount() >= WARRIOR_REQUIRED_FAST_SAMPLES && span >= WARRIOR_MIN_SPAN_TICKS) {
						return new DetectionResult(
								id,
								ChiefType.WARRIOR,
								String.format("sustained fast speed %.2f vs baseline %.2f (%d samples over %d ticks)",
										state.getLastHorizSpeed(), baselineSpeed, state.getFastSpeedSampleCount(), span)
						);
					}
				}
			}
		}

		return null;
	}

	private double computeOtherChiefsBaselineSpeed(
			int excludeId,
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, WolfTrackState> trackedWolves
	) {
		double speedSum = 0.0;
		int movingCount = 0;
		for (Integer otherId : activeOwnedChiefs.keySet()) {
			if (otherId == excludeId) {
				continue;
			}
			WolfTrackState otherState = trackedWolves.get(otherId);
			if (otherState != null && otherState.hasPreviousPos() && !otherState.isDowned()
					&& otherState.getLastHorizSpeed() >= MIN_MOVING_SPEED
					&& otherState.getLastHorizSpeed() <= WARRIOR_MAX_RUN_SPEED) {
				speedSum += otherState.getLastHorizSpeed();
				movingCount++;
			}
		}
		return movingCount > 0 ? (speedSum / movingCount) : -1.0;
	}

	private DetectionResult detectPhase1BossFloatChief(
			Wolf bossWolf,
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, WolfTrackState> trackedWolves,
			boolean bossVanished
	) {
		Integer candidateId = null;
		ChiefType candidateType = null;
		String matchDetail = null;

		// Method A: Boss wolf entity floated onto a clearly separated chief
		if (bossWolf != null) {
			Integer closestId = null;
			ChiefType closestType = null;
			double bestHorizSqr = Double.MAX_VALUE;
			double secondHorizSqr = Double.MAX_VALUE;

			double bx = bossWolf.getX();
			double by = bossWolf.getY();
			double bz = bossWolf.getZ();

			for (Map.Entry<Integer, Wolf> entry : activeOwnedChiefs.entrySet()) {
				int id = entry.getKey();
				Wolf chief = entry.getValue();
				WolfTrackState state = trackedWolves.get(id);
				if (state == null || state.getChiefType() == null || state.isDowned()) {
					continue;
				}
				if (Math.abs(chief.getY() - by) > PHASE1_FLOAT_MAX_DY) {
					continue;
				}
				double dx = chief.getX() - bx;
				double dz = chief.getZ() - bz;
				double horizSqr = dx * dx + dz * dz;
				if (horizSqr < bestHorizSqr) {
					secondHorizSqr = bestHorizSqr;
					bestHorizSqr = horizSqr;
					closestId = id;
					closestType = state.getChiefType();
				} else if (horizSqr < secondHorizSqr) {
					secondHorizSqr = horizSqr;
				}
			}

			double maxHorizSqr = bossVanished ? PHASE1_FLOAT_MAX_HORIZ_DIST_SQR : PHASE1_FLOAT_VISIBLE_MAX_HORIZ_DIST_SQR;
			if (closestId != null && closestType != null && bestHorizSqr <= maxHorizSqr) {
				double bestDist = Math.sqrt(bestHorizSqr);
				double secondDist = secondHorizSqr < Double.MAX_VALUE ? Math.sqrt(secondHorizSqr) : 99.0;
				if ((secondDist - bestDist) >= PHASE1_FLOAT_MARGIN) {
					candidateId = closestId;
					candidateType = closestType;
					matchDetail = String.format("boss-float inv=%s horizDist=%.2f next=%.2f",
							bossVanished, bestDist, secondDist);
				}
			}
		}

		// Method B: While boss is vanished, a single non-downed chief carries the Packmaster Soul hologram
		if (candidateId == null && bossVanished) {
			Integer holoChiefId = null;
			ChiefType holoChiefType = null;
			int holoMatches = 0;
			for (Integer id : activeOwnedChiefs.keySet()) {
				WolfTrackState state = trackedWolves.get(id);
				if (state == null || state.getChiefType() == null || state.isDowned() || state.getLastLabel().isEmpty()) {
					continue;
				}
				if (state.getLastLabel().toLowerCase(Locale.ROOT).contains("packmaster soul")) {
					holoChiefId = id;
					holoChiefType = state.getChiefType();
					holoMatches++;
				}
			}
			if (holoMatches == 1 && holoChiefId != null && holoChiefType != null) {
				candidateId = holoChiefId;
				candidateType = holoChiefType;
				matchDetail = "Packmaster Soul hologram over chief";
			}
		}

		if (candidateId == null || candidateType == null) {
			resetPhase1FloatCandidate();
			return null;
		}

		if (candidateId.equals(this.phase1FloatCandidateId)) {
			this.phase1FloatMatchTicks++;
		} else {
			this.phase1FloatCandidateId = candidateId;
			this.phase1FloatMatchTicks = 1;
		}

		int requiredTicks = bossVanished ? PHASE1_FLOAT_REQUIRED_TICKS : PHASE1_FLOAT_VISIBLE_REQUIRED_TICKS;
		if (this.phase1FloatMatchTicks >= requiredTicks) {
			String reason = String.format("Phase 1 %s (ticks=%d)", matchDetail, this.phase1FloatMatchTicks);
			resetPhase1FloatCandidate();
			return new DetectionResult(candidateId, candidateType, reason);
		}
		return null;
	}

	private int countRecentOrangeBlocksNear(double x, double y, double z) {
		int count = 0;
		for (OrangeBlockEvent event : this.recentOrangeBlocks) {
			double dx = event.x() - x;
			double dy = event.y() - y;
			double dz = event.z() - z;
			if (dx * dx + dy * dy + dz * dz <= HOWLING_ORANGE_BLOCK_RADIUS_SQR) {
				count++;
			}
		}
		return count;
	}
}
