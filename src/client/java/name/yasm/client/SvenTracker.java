package name.yasm.client;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import name.yasm.client.config.YasmConfig;
import name.yasm.client.debug.YasmDebugLogger;
import name.yasm.client.sven.ChiefType;
import name.yasm.client.sven.HologramScanner;
import name.yasm.client.sven.PossessedChiefDetector;
import name.yasm.client.sven.PossessedChiefDetector.DetectionResult;
import name.yasm.client.sven.PossessedChiefDetector.FightPhase;
import name.yasm.client.sven.SkyBlockDetector;
import name.yasm.client.sven.WolfTrackState;
import name.yasm.client.sven.WolfTrackState.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Strictly read-only client-side coordinator for T5 Sven Packmaster (Packmaster Soul)
 * and its Alpha Chiefs. Never modifies entities, hitboxes, packets, or inputs,
 * never highlights invisible entities, and strictly enforces visual line-of-sight.
 */
public final class SvenTracker {
	private static final double SCAN_RADIUS = 48.0;
	private static final long TEST_PREVIEW_DURATION_MS = 6000L;
	private static final long SNAPSHOT_LOG_INTERVAL_TICKS = 10L;
	private static final long OUTLINE_LOG_THROTTLE_MS = 2000L;
	private static final long VULNERABLE_EXIT_GRACE_TICKS = 6L;
	private static final long MIN_VULNERABLE_DURATION_TICKS = 20L;

	private static final SvenTracker INSTANCE = new SvenTracker();

	private final Set<Integer> bossEntityIds = new HashSet<>();
	private final Set<Integer> ownedChiefEntityIds = new HashSet<>();
	private final Map<Integer, WolfTrackState> trackedWolves = new HashMap<>();
	private final Map<Integer, Long> lastOutlineLogMs = new HashMap<>();
	private final PossessedChiefDetector chiefDetector = new PossessedChiefDetector();

	private WeakReference<ClientLevel> lastLevelRef = new WeakReference<>(null);
	private long tickCounter = 0L;

	private Integer currentBossId = null;
	private boolean bossVulnerable = false;
	private boolean bossVanished = false;
	private long bossVanishedSinceTick = 0L;
	private long vulnerableEnteredTick = 0L;
	private long lastVulnerableTagTick = 0L;
	private int completedVulnerablePhases = 0;
	private double lastBossHpRatio = -1.0;
	private FightPhase currentFightPhase = FightPhase.PHASE_1;
	private boolean loggedBossNearbyEntities = false;

	private Integer lockedPossessedChiefId = null;
	private ChiefType lockedChiefType = null;
	private long chiefDetectedAtMillis = 0L;

	// Test/preview override for HUD testing outside of a fight
	private ChiefType testChiefType = null;
	private long testChiefStartedAtMillis = 0L;

	private SvenTracker() {
	}

	public static SvenTracker getInstance() {
		return INSTANCE;
	}

	public static long monotonicMillis() {
		return System.nanoTime() / 1_000_000L;
	}

	public void onEndClientTick(Minecraft client) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled()) {
			reset();
			return;
		}

		if (this.testChiefType != null && (monotonicMillis() - this.testChiefStartedAtMillis) > TEST_PREVIEW_DURATION_MS) {
			this.testChiefType = null;
		}

		ClientLevel level = client.level;
		LocalPlayer player = client.player;
		if (level == null || player == null) {
			reset();
			return;
		}
		if (level != this.lastLevelRef.get()) {
			reset();
			this.lastLevelRef = new WeakReference<>(level);
		}

		this.tickCounter++;
		this.chiefDetector.pruneExpiredOrangeEvents(this.tickCounter);

		// On Hypixel SkyBlock, stay completely idle until a Sven Packmaster boss has actually spawned
		if (this.currentBossId == null && this.ownedChiefEntityIds.isEmpty()
				&& SkyBlockDetector.isSkyBlockWithoutSvenBoss(level)) {
			if (!this.trackedWolves.isEmpty()) {
				this.trackedWolves.clear();
			}
			return;
		}

		AABB scanBox = player.getBoundingBox().inflate(SCAN_RADIUS);
		List<Wolf> wolves = level.getEntitiesOfClass(Wolf.class, scanBox, wolf -> wolf.isAlive() && !wolf.isRemoved());

		this.bossEntityIds.clear();
		this.ownedChiefEntityIds.clear();
		if (wolves.isEmpty()) {
			if (this.currentBossId != null || this.lockedPossessedChiefId != null) {
				YasmDebugLogger.logWolf("FIGHT", "No wolves remaining; clearing boss/chief state.");
			}
			this.trackedWolves.clear();
			resetFightState("no wolves remaining");
			return;
		}

		String playerName = player.getScoreboardName();
		String ownerMarker = (playerName + "'s slayer boss").toLowerCase(Locale.ROOT);
		Map<Integer, StringBuilder> wolfLabels = HologramScanner.matchHologramsToWolves(level, scanBox, wolves);

		ScanResult scanResult = classifyWolves(player, wolves, wolfLabels, ownerMarker);
		updateBossLifecycle(level, playerName, scanResult, wolfLabels);

		// Clean up despawned / dead wolves
		this.trackedWolves.entrySet().removeIf(entry -> entry.getValue().getLastSeenTick() != this.tickCounter);
		this.lastOutlineLogMs.keySet().retainAll(this.trackedWolves.keySet());

		validateLockedChief(scanResult.activeOwnedChiefs());

		// Detect possessed chief among ONLY the player's own Alpha Chiefs
		if (!scanResult.activeOwnedChiefs().isEmpty() && config.isChiefFeatureEnabled()) {
			runChiefDetection(player, scanResult.detectedBossWolf(), scanResult.activeOwnedChiefs(), config);
		} else if (!config.isChiefFeatureEnabled()) {
			clearLockedChief("chief features disabled");
		}

		// Periodic 0.5s telemetry snapshot while an owned fight is active
		if (!scanResult.activeOwnedWolves().isEmpty() && (this.tickCounter % SNAPSHOT_LOG_INTERVAL_TICKS == 0L)) {
			logFightSnapshot(player, scanResult.detectedBossWolf(), scanResult.activeOwnedWolves());
		}
	}

	private record ScanResult(
			Map<Integer, Wolf> activeOwnedChiefs,
			Map<Integer, Wolf> activeOwnedWolves,
			Wolf detectedBossWolf,
			boolean sawBossVulnerableTag
	) {
	}

	private ScanResult classifyWolves(
			LocalPlayer player,
			List<Wolf> wolves,
			Map<Integer, StringBuilder> wolfLabels,
			String ownerMarker
	) {
		// Pre-index already-confirmed live boss & chief types so random wolves (e.g. Restless Spirit)
		// walking under a boss/chief hologram can never steal a BOSS or CHIEF role.
		boolean hasLiveBoss = false;
		EnumSet<ChiefType> liveChiefTypes = EnumSet.noneOf(ChiefType.class);
		for (Wolf wolf : wolves) {
			WolfTrackState existing = this.trackedWolves.get(wolf.getId());
			if (existing != null && existing.isOwnedByPlayer()) {
				if (existing.getRole() == Role.BOSS) {
					hasLiveBoss = true;
				} else if (existing.getRole() == Role.CHIEF && existing.getChiefType() != null) {
					liveChiefTypes.add(existing.getChiefType());
				}
			}
		}

		Map<Integer, Wolf> activeOwnedChiefs = new HashMap<>();
		Map<Integer, Wolf> activeOwnedWolves = new HashMap<>();
		Wolf detectedBossWolf = null;
		boolean sawBossVulnerableTag = false;

		for (Wolf wolf : wolves) {
			int id = wolf.getId();
			String combinedLabel = HologramScanner.getCombinedLabel(wolf, wolfLabels);
			String lower = combinedLabel.toLowerCase(Locale.ROOT);

			WolfTrackState state = this.trackedWolves.computeIfAbsent(id, k -> new WolfTrackState());
			state.markSeen(this.tickCounter, combinedLabel);

			if (state.getRole() == Role.UNKNOWN && !state.isOwnedByPlayer()
					&& HologramScanner.isNonSlayerMobLabel(lower) && !lower.contains("'s slayer boss")) {
				state.setRole(Role.NON_SLAYER);
				continue;
			}

			if (!state.isOwnedByPlayer() && state.getRole() != Role.OTHER_PLAYER && state.getRole() != Role.NON_SLAYER) {
				if (lower.contains(ownerMarker)) {
					if (!HologramScanner.isNonSlayerMobLabel(lower)) {
						state.setOwnedByPlayer(true);
					}
				} else if (lower.contains("'s slayer boss")) {
					state.setRole(Role.OTHER_PLAYER);
					YasmDebugLogger.logWolf("ENTITY", String.format("Ignored OTHER player slayer #%d dist=%.1f tag=\"%s\"",
							id, wolf.distanceTo(player), combinedLabel));
				}
			}

			if (state.getRole() == Role.OTHER_PLAYER || state.getRole() == Role.NON_SLAYER || !state.isOwnedByPlayer()) {
				continue;
			}

			if (state.getRole() == Role.UNKNOWN) {
				if (HologramScanner.isNonSlayerMobLabel(lower)) {
					continue;
				}
				if (HologramScanner.isPackmasterBossLabel(lower)) {
					if (!hasLiveBoss) {
						state.setRole(Role.BOSS);
						hasLiveBoss = true;
						YasmDebugLogger.logWolf("ENTITY", String.format(
								"Confirmed OWNED BOSS #%d inv=%s pos=(%.1f,%.1f,%.1f) tag=\"%s\"",
								id, wolf.isInvisible(), wolf.getX(), wolf.getY(), wolf.getZ(), combinedLabel
						));
					}
				} else {
					ChiefType parsed = HologramScanner.parseChiefType(lower);
					if (parsed != null && !liveChiefTypes.contains(parsed)) {
						state.setRole(Role.CHIEF);
						state.setChiefType(parsed);
						liveChiefTypes.add(parsed);
						YasmDebugLogger.logWolf("ENTITY", String.format(
								"Confirmed OWNED CHIEF #%d type=%s inv=%s pos=(%.1f,%.1f,%.1f) tag=\"%s\"",
								id, parsed.displayName(), wolf.isInvisible(), wolf.getX(), wolf.getY(), wolf.getZ(), combinedLabel
						));
					}
				}
			} else if (state.getRole() == Role.CHIEF && state.getChiefType() == null) {
				state.setChiefType(HologramScanner.parseChiefType(lower));
			}

			// Parse boss HP & Vulnerable state from any owned wolf carrying the Packmaster Soul hologram
			if (lower.contains("packmaster soul")) {
				double hpRatio = HologramScanner.parseBossHpRatio(combinedLabel);
				if (hpRatio >= 0.0) {
					this.lastBossHpRatio = hpRatio;
				}
				if (lower.contains("vulnerable")) {
					sawBossVulnerableTag = true;
				}
			}

			if (state.getRole() == Role.BOSS) {
				this.bossEntityIds.add(id);
				activeOwnedWolves.put(id, wolf);
				if (detectedBossWolf == null || (this.currentBossId != null && id == this.currentBossId)) {
					detectedBossWolf = wolf;
				}
				if (lower.contains("vulnerable")) {
					sawBossVulnerableTag = true;
				}
			} else if (state.getRole() == Role.CHIEF) {
				state.setDowned(HologramScanner.isDownedHpLabel(combinedLabel));
				this.ownedChiefEntityIds.add(id);
				activeOwnedChiefs.put(id, wolf);
				activeOwnedWolves.put(id, wolf);
			}
		}

		return new ScanResult(activeOwnedChiefs, activeOwnedWolves, detectedBossWolf, sawBossVulnerableTag);
	}

	private void updateBossLifecycle(
			ClientLevel level,
			String playerName,
			ScanResult scan,
			Map<Integer, StringBuilder> wolfLabels
	) {
		Wolf detectedBossWolf = scan.detectedBossWolf();
		Integer detectedBossId = detectedBossWolf != null ? detectedBossWolf.getId() : null;
		boolean bossCurrentlyVanished = detectedBossWolf != null
				? detectedBossWolf.isInvisible()
				: (!scan.activeOwnedChiefs().isEmpty() && !scan.sawBossVulnerableTag() && !this.bossVulnerable);

		if (detectedBossId != null && !detectedBossId.equals(this.currentBossId)) {
			this.currentBossId = detectedBossId;
			this.bossVulnerable = false;
			this.bossVanished = bossCurrentlyVanished;
			this.bossVanishedSinceTick = bossCurrentlyVanished ? this.tickCounter : 0L;
			this.vulnerableEnteredTick = 0L;
			this.lastVulnerableTagTick = 0L;
			this.completedVulnerablePhases = 0;
			this.lastBossHpRatio = HologramScanner.parseBossHpRatio(
					HologramScanner.getCombinedLabel(detectedBossWolf, wolfLabels)
			);
			this.currentFightPhase = determineFightPhase();
			this.chiefDetector.resetPhase1FloatCandidate();
			this.loggedBossNearbyEntities = false;
			YasmDebugLogger.logConfigSnapshot(playerName);
			YasmDebugLogger.logWolf("FIGHT", String.format(
					"New Packmaster Boss fight started: boss=#%d phase=%s hp=%.0f%%",
					detectedBossId, this.currentFightPhase,
					this.lastBossHpRatio >= 0.0 ? this.lastBossHpRatio * 100.0 : -1.0
			));
			clearLockedChief("new boss spawned");
		} else if (detectedBossId == null && this.currentBossId != null && !this.trackedWolves.containsKey(this.currentBossId)) {
			YasmDebugLogger.logWolf("FIGHT", "Packmaster Boss #" + this.currentBossId + " died/despawned.");
			resetFightState("boss died/despawned");
		}

		// Debounce Vulnerable state so 1-tick hologram handoffs do not flicker transitions
		if (scan.sawBossVulnerableTag()) {
			this.lastVulnerableTagTick = this.tickCounter;
		}
		boolean bossCurrentlyVulnerable = scan.sawBossVulnerableTag()
				|| (this.bossVulnerable && (this.tickCounter - this.lastVulnerableTagTick) <= VULNERABLE_EXIT_GRACE_TICKS);

		if (detectedBossWolf != null && bossCurrentlyVulnerable && !this.loggedBossNearbyEntities) {
			this.loggedBossNearbyEntities = true;
			logEntitiesNearBoss(level, detectedBossWolf);
		}

		if (bossCurrentlyVulnerable && !this.bossVulnerable) {
			this.vulnerableEnteredTick = this.tickCounter;
			YasmDebugLogger.logWolf("PHASE", "Boss entered VULNERABLE state; pausing chief detection.");
			clearLockedChief("boss became vulnerable");
			this.chiefDetector.clearSignals(this.trackedWolves);
		} else if (!bossCurrentlyVulnerable && this.bossVulnerable) {
			if ((this.tickCounter - this.vulnerableEnteredTick) >= MIN_VULNERABLE_DURATION_TICKS) {
				this.completedVulnerablePhases++;
			}
			YasmDebugLogger.logWolf("PHASE", String.format(
					"Boss exited VULNERABLE state (completedVuln=%d, hp=%.0f%%).",
					this.completedVulnerablePhases,
					this.lastBossHpRatio >= 0.0 ? this.lastBossHpRatio * 100.0 : -1.0
			));
		}

		if (this.bossVanished && !bossCurrentlyVanished) {
			this.bossVanishedSinceTick = 0L;
			YasmDebugLogger.logWolf("PHASE", "Boss reappeared (visible); clearing chief lock.");
			clearLockedChief("boss reappeared");
			this.chiefDetector.clearSignals(this.trackedWolves);
		} else if (!this.bossVanished && bossCurrentlyVanished) {
			this.bossVanishedSinceTick = this.tickCounter;
			this.currentFightPhase = determineFightPhase();
			YasmDebugLogger.logWolf("PHASE", String.format(
					"Boss vanished (possession phase active, phase=%s, hp=%.0f%%); enabling chief detection.",
					this.currentFightPhase,
					this.lastBossHpRatio >= 0.0 ? this.lastBossHpRatio * 100.0 : -1.0
			));
			this.chiefDetector.clearSignals(this.trackedWolves);
		}

		this.bossVulnerable = bossCurrentlyVulnerable;
		this.bossVanished = bossCurrentlyVanished;
		this.currentFightPhase = determineFightPhase();
	}

	private void validateLockedChief(Map<Integer, Wolf> activeOwnedChiefs) {
		if (this.lockedPossessedChiefId == null) {
			return;
		}
		Wolf lockedWolf = activeOwnedChiefs.get(this.lockedPossessedChiefId);
		WolfTrackState lockedState = this.trackedWolves.get(this.lockedPossessedChiefId);
		if (lockedWolf == null || !lockedWolf.isAlive() || lockedWolf.isRemoved()) {
			clearLockedChief("locked chief despawned");
		} else if (lockedState != null && lockedState.isDowned()) {
			clearLockedChief("locked chief reached 0/8M HP");
		}
	}

	private void runChiefDetection(
			LocalPlayer player,
			Wolf detectedBossWolf,
			Map<Integer, Wolf> activeOwnedChiefs,
			YasmConfig config
	) {
		boolean scattered = this.chiefDetector.updateKinematicsAndDetectScatter(
				player, activeOwnedChiefs, this.trackedWolves, this.tickCounter
		);
		if (scattered) {
			clearLockedChief("phase scatter reset");
			return;
		}

		if (this.bossVulnerable || this.lockedPossessedChiefId != null) {
			this.chiefDetector.resetPhase1FloatCandidate();
			return;
		}

		DetectionResult result = this.chiefDetector.detectPossessedChief(
				detectedBossWolf,
				activeOwnedChiefs,
				this.trackedWolves,
				this.currentFightPhase,
				this.bossVanished,
				this.bossVanishedSinceTick,
				this.tickCounter,
				config
		);
		if (result != null) {
			lockPossessedChief(result.entityId(), result.chiefType(), result.reason());
		}
	}

	/**
	 * Read-only listener invoked when the client receives a block state update.
	 */
	public void onBlockStateChanged(BlockPos pos, BlockState newState) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !config.isChiefFeatureEnabled() || !config.isDetectHowling()) {
			return;
		}
		if (this.ownedChiefEntityIds.isEmpty()) {
			return;
		}
		this.chiefDetector.onBlockStateChanged(pos, newState, this.tickCounter);
	}

	/**
	 * Returns true if this entity is the player's visible T5 Sven boss and is in direct
	 * visual line-of-sight (used for fullbright boss tint & depth-tested beacon marker).
	 */
	public boolean shouldHighlightBoss(Entity entity) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !config.isHighlightBoss() || !isVisibleWolf(entity)) {
			return false;
		}
		if (!this.bossEntityIds.contains(entity.getId())) {
			return false;
		}
		return isInVisualLineOfSight(entity);
	}

	/**
	 * Returns true if this entity is the player's visible, locked possessed Alpha Chief
	 * and is in direct visual line-of-sight (used for fullbright model tint & beacon marker).
	 */
	public boolean shouldHighlightPossessedChief(Entity entity) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !config.isHighlightPossessedChief() || !isVisibleWolf(entity)) {
			return false;
		}
		if (this.lockedPossessedChiefId == null || this.lockedPossessedChiefId != entity.getId()) {
			return false;
		}
		return isInVisualLineOfSight(entity);
	}

	/**
	 * Returns true if this entity is a highlighted target, is visible (not invisible),
	 * AND is in direct visual line-of-sight (strictly prevents X-ray / invisible-entity ESP).
	 */
	public boolean shouldHighlight(Entity entity) {
		return getVisibleHighlightColor(entity) >= 0;
	}

	/**
	 * Returns the configured RGB color if this entity is highlighted, visible, and in
	 * direct visual line-of-sight, or {@code -1} otherwise.
	 */
	public int getVisibleHighlightColor(Entity entity) {
		int color = getHighlightColor(entity);
		if (color < 0 || !isInVisualLineOfSight(entity)) {
			return -1;
		}
		return color;
	}

	/**
	 * Returns true if this entity is one of the player's non-possessed Alpha Chiefs
	 * (or an invisible boss wolf) whose default/Skyblocker red glow should be hidden.
	 */
	public boolean shouldSuppressGlow(Entity entity) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !(entity instanceof Wolf)) {
			return false;
		}
		int id = entity.getId();
		if (this.bossEntityIds.contains(id) && entity.isInvisible()) {
			return true;
		}
		if (!config.isHideOtherChiefGlow() || !this.ownedChiefEntityIds.contains(id)) {
			return false;
		}
		return this.lockedPossessedChiefId == null || this.lockedPossessedChiefId != id;
	}

	/**
	 * Returns the configured RGB glow color ({@code 0x000000 - 0xFFFFFF}) if this entity
	 * is the player's possessed Alpha Chief or visible T5 Sven boss, or {@code -1} otherwise.
	 * Note: callers that enable glowing MUST also enforce line-of-sight via {@link #shouldHighlight(Entity)}.
	 */
	public int getHighlightColor(Entity entity) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !isVisibleWolf(entity)) {
			return -1;
		}
		int id = entity.getId();
		if (config.isHighlightPossessedChief() && this.lockedPossessedChiefId != null && this.lockedPossessedChiefId == id) {
			return config.getChiefColor();
		}
		if (config.isHighlightBoss() && this.bossEntityIds.contains(id)) {
			return config.getBossColor();
		}
		return -1;
	}

	/**
	 * Throttled debug log called from EntityRendererOutlineMixin for owned boss/chiefs.
	 */
	public void logOutlineRenderState(Entity entity, int beforeOutline, int afterOutline, boolean suppressed, boolean highlighted) {
		if (!YasmDebugLogger.isWolfLogEnabled() || !(entity instanceof Wolf)) {
			return;
		}
		int id = entity.getId();
		if (!this.bossEntityIds.contains(id) && !this.ownedChiefEntityIds.contains(id)) {
			return;
		}
		long now = monotonicMillis();
		Long prev = this.lastOutlineLogMs.get(id);
		if (prev != null && (now - prev) < OUTLINE_LOG_THROTTLE_MS) {
			return;
		}
		this.lastOutlineLogMs.put(id, now);
		WolfTrackState state = this.trackedWolves.get(id);
		String roleStr = this.bossEntityIds.contains(id) ? "BOSS"
				: (this.lockedPossessedChiefId != null && this.lockedPossessedChiefId == id
						? "POSSESSED:" + this.lockedChiefType
						: "CHIEF:" + (state != null ? state.getChiefType() : "?"));
		YasmDebugLogger.logWolf("OUTLINE", String.format(
				"#%d [%s] inv=%s before=0x%08X -> after=0x%08X (suppressed=%s highlighted=%s)",
				id, roleStr, entity.isInvisible(), beforeOutline, afterOutline, suppressed, highlighted
		));
	}

	public ChiefType getActiveHudChiefType() {
		if (this.lockedPossessedChiefId != null && this.lockedChiefType != null) {
			return this.lockedChiefType;
		}
		return this.testChiefType;
	}

	public long getActiveHudDetectedAtMillis() {
		if (this.lockedPossessedChiefId != null && this.lockedChiefType != null) {
			return this.chiefDetectedAtMillis;
		}
		return this.testChiefStartedAtMillis;
	}

	public void triggerTestChief(ChiefType type) {
		this.testChiefType = type;
		this.testChiefStartedAtMillis = type != null ? monotonicMillis() : 0L;
		YasmDebugLogger.logWolf("TEST", "Triggered test chief HUD: " + (type != null ? type.displayName() : "clear"));
	}

	public void clearChiefLockCommand() {
		clearLockedChief("manual /yasm reset");
		this.testChiefType = null;
	}

	public void dumpNearbyWolves(Minecraft client) {
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player == null || level == null) {
			return;
		}
		AABB scanBox = player.getBoundingBox().inflate(SCAN_RADIUS);
		List<Wolf> wolves = level.getEntitiesOfClass(Wolf.class, scanBox, wolf -> wolf.isAlive() && !wolf.isRemoved());
		Map<Integer, StringBuilder> labels = HologramScanner.matchHologramsToWolves(level, scanBox, wolves);

		YasmDebugLogger.logConfigSnapshot(player.getScoreboardName());
		YasmDebugLogger.logWolf("MANUAL_DUMP", String.format(
				"wolves=%d boss=%s vuln=%s locked=%s (%s)",
				wolves.size(),
				this.currentBossId != null ? "#" + this.currentBossId : "none",
				this.bossVulnerable,
				this.lockedChiefType != null ? this.lockedChiefType.displayName() : "none",
				this.lockedPossessedChiefId != null ? "#" + this.lockedPossessedChiefId : "none"
		));

		player.sendSystemMessage(Component.literal("§b[YASM Debug]§r Owner: §f" + player.getScoreboardName()
				+ " §r| Wolves: §e" + wolves.size()
				+ " §r| Boss: §c" + (this.currentBossId != null ? "#" + this.currentBossId : "none")
				+ " §r| Locked: §a" + (this.lockedChiefType != null
						? this.lockedChiefType.displayName() + " (#" + this.lockedPossessedChiefId + ")" : "none")));

		for (Wolf wolf : wolves) {
			WolfTrackState state = this.trackedWolves.get(wolf.getId());
			String role;
			String plainRole;
			if (this.bossEntityIds.contains(wolf.getId())) {
				role = "§cBOSS";
				plainRole = "BOSS";
			} else if (this.lockedPossessedChiefId != null && this.lockedPossessedChiefId == wolf.getId()) {
				role = "§aPOSSESSED:" + (this.lockedChiefType != null ? this.lockedChiefType.displayName() : "?");
				plainRole = "POSSESSED:" + (this.lockedChiefType != null ? this.lockedChiefType.displayName() : "?");
			} else if (state != null && state.getRole() == Role.CHIEF) {
				role = "§eCHIEF:" + (state.getChiefType() != null ? state.getChiefType().displayName() : "?");
				plainRole = "CHIEF:" + (state.getChiefType() != null ? state.getChiefType().displayName() : "?");
			} else if (state != null && state.getRole() == Role.OTHER_PLAYER) {
				role = "§8OTHER";
				plainRole = "OTHER";
			} else {
				role = "§7NONE";
				plainRole = "NONE";
			}
			String label = HologramScanner.getCombinedLabel(wolf, labels);
			double speed = state != null ? state.getLastHorizSpeed() : 0.0;
			boolean los = hasVisualLineOfSight(player, wolf);
			int hlColor = getHighlightColor(wolf);
			boolean suppress = shouldSuppressGlow(wolf);

			YasmDebugLogger.logWolf("MANUAL_DUMP", String.format(
					"  #%d [%s] inv=%s dist=%.1f spd=%.2f los=%s hl=%s suppress=%s tag=\"%s\"",
					wolf.getId(), plainRole, wolf.isInvisible(), wolf.distanceTo(player),
					speed, los, hlColor >= 0 ? String.format("#%06X", hlColor) : "none", suppress, label
			));
			player.sendSystemMessage(Component.literal(String.format(
					"  §7#%d [%s§7] inv=%s dist=%.1f spd=%.2f tag=\"%s\"",
					wolf.getId(), role, wolf.isInvisible() ? "Y" : "N", wolf.distanceTo(player), speed, label
			)));
		}

		Path logPath = YasmDebugLogger.getLogFilePath();
		if (logPath != null) {
			player.sendSystemMessage(Component.literal("§b[YASM]§r Saved debug log to: §e" + logPath.getFileName()));
		}
	}

	public void reset() {
		this.bossEntityIds.clear();
		this.ownedChiefEntityIds.clear();
		this.trackedWolves.clear();
		this.lastOutlineLogMs.clear();
		this.chiefDetector.reset();
		resetFightState("tracker reset");
		this.lastLevelRef = new WeakReference<>(null);
		this.tickCounter = 0L;
	}

	private void lockPossessedChief(int entityId, ChiefType type, String reason) {
		this.lockedPossessedChiefId = entityId;
		this.lockedChiefType = type;
		this.chiefDetectedAtMillis = monotonicMillis();
		YasmDebugLogger.logWolf("LOCK", String.format("LOCKED #%d as %s | reason: %s", entityId, type.displayName(), reason));
		if (YasmConfig.get().isDebugChat()) {
			LocalPlayer player = Minecraft.getInstance().player;
			if (player != null) {
				player.sendSystemMessage(Component.literal(
						"§b[YASM]§r Locked Possessed Chief: §a" + type.displayName() + " §7(#" + entityId + ")"
				));
			}
		}
	}

	private void clearLockedChief(String reason) {
		if (this.lockedPossessedChiefId != null) {
			YasmDebugLogger.logWolf("LOCK", String.format(
					"CLEARED lock #%d (%s) | reason: %s",
					this.lockedPossessedChiefId,
					this.lockedChiefType != null ? this.lockedChiefType.displayName() : "?",
					reason
			));
		}
		this.lockedPossessedChiefId = null;
		this.lockedChiefType = null;
		this.chiefDetectedAtMillis = 0L;
	}

	private void resetFightState(String lockClearReason) {
		this.currentBossId = null;
		this.bossVulnerable = false;
		this.bossVanished = false;
		this.bossVanishedSinceTick = 0L;
		this.vulnerableEnteredTick = 0L;
		this.lastVulnerableTagTick = 0L;
		this.completedVulnerablePhases = 0;
		this.lastBossHpRatio = -1.0;
		this.currentFightPhase = FightPhase.PHASE_1;
		this.chiefDetector.resetPhase1FloatCandidate();
		this.loggedBossNearbyEntities = false;
		clearLockedChief(lockClearReason);
	}

	private FightPhase determineFightPhase() {
		if (this.lastBossHpRatio >= 0.0) {
			if (this.lastBossHpRatio > 0.70) {
				return FightPhase.PHASE_1;
			}
			if (this.lastBossHpRatio > 0.35) {
				return FightPhase.PHASE_2;
			}
			return FightPhase.PHASE_3;
		}
		if (this.completedVulnerablePhases == 0) {
			return FightPhase.PHASE_1;
		}
		if (this.completedVulnerablePhases == 1) {
			return FightPhase.PHASE_2;
		}
		return FightPhase.PHASE_3;
	}

	private void logEntitiesNearBoss(ClientLevel level, Wolf bossWolf) {
		AABB nearBoss = bossWolf.getBoundingBox().inflate(3.0);
		List<Entity> nearby = level.getEntities(
				bossWolf, nearBoss, e -> !(e instanceof ArmorStand) && !(e instanceof Display.TextDisplay)
		);
		YasmDebugLogger.logWolf("BOSS_INSPECT", String.format(
				"Boss #%d inv=%s baby=%s scale=%.2f | nearby non-hologram entities: %d",
				bossWolf.getId(), bossWolf.isInvisible(), bossWolf.isBaby(), bossWolf.getScale(), nearby.size()
		));
		for (Entity e : nearby) {
			YasmDebugLogger.logWolf("BOSS_INSPECT", String.format(
					"  #%d type=%s inv=%s dist=%.2f name=\"%s\"",
					e.getId(), e.getType().toShortString(), e.isInvisible(), e.distanceTo(bossWolf),
					e.getCustomName() != null ? HologramScanner.stripFormatting(e.getCustomName().getString()) : ""
			));
		}
	}

	private void logFightSnapshot(LocalPlayer player, Wolf bossWolf, Map<Integer, Wolf> activeOwnedWolves) {
		YasmDebugLogger.logWolf("TICK", String.format(
				"tick=%d phase=%s hp=%.0f%% vuln=%s cd=%s boss=%s locked=%s",
				this.tickCounter, this.currentFightPhase,
				this.lastBossHpRatio >= 0.0 ? this.lastBossHpRatio * 100.0 : -1.0,
				this.bossVulnerable, this.chiefDetector.isOnCooldown(this.tickCounter),
				this.currentBossId != null ? "#" + this.currentBossId : "none",
				this.lockedChiefType != null ? this.lockedChiefType.displayName() + "(#" + this.lockedPossessedChiefId + ")" : "none"
		));
		for (Map.Entry<Integer, Wolf> entry : activeOwnedWolves.entrySet()) {
			int id = entry.getKey();
			Wolf wolf = entry.getValue();
			WolfTrackState state = this.trackedWolves.get(id);
			if (state == null) {
				continue;
			}
			String roleStr = state.getRole() == Role.BOSS ? "BOSS"
					: (this.lockedPossessedChiefId != null && this.lockedPossessedChiefId == id
							? "POSSESSED:" + this.lockedChiefType
							: "CHIEF:" + state.getChiefType());
			boolean los = hasVisualLineOfSight(player, wolf);
			int hlColor = getHighlightColor(wolf);
			boolean suppress = shouldSuppressGlow(wolf);
			String bossDistStr = (state.getRole() == Role.CHIEF && bossWolf != null)
					? String.format(" bDist=%.2f", Math.hypot(wolf.getX() - bossWolf.getX(), wolf.getZ() - bossWolf.getZ()))
					: "";
			YasmDebugLogger.logWolf("TICK", String.format(
					"  #%d [%s] inv=%s down=%s dist=%.1f%s spd=%.2f dy=%.2f fastN=%d jmpN=%d los=%s hl=%s sup=%s tag=\"%s\"",
					id, roleStr, wolf.isInvisible(), state.isDowned(), wolf.distanceTo(player), bossDistStr,
					state.getLastHorizSpeed(), state.getLastDy(), state.getFastSpeedSampleCount(),
					state.getRangerJumpSampleCount(), los,
					hlColor >= 0 ? String.format("#%06X", hlColor) : "none", suppress, state.getLastLabel()
			));
		}
	}

	private static boolean isVisibleWolf(Entity entity) {
		return entity instanceof Wolf && entity.isAlive() && !entity.isRemoved() && !entity.isInvisible();
	}

	private static boolean isInVisualLineOfSight(Entity target) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && hasVisualLineOfSight(player, target);
	}

	private static boolean hasVisualLineOfSight(LocalPlayer player, Entity target) {
		return player.hasLineOfSight(target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target.getEyeY())
				|| player.hasLineOfSight(target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
						target.getY() + target.getBbHeight() * 0.5);
	}
}
