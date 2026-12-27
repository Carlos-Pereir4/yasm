package name.yasm.client.sven;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Matches floating hologram entities ({@link ArmorStand} and {@link Display.TextDisplay})
 * to nearby {@link Wolf} entities and parses Hypixel SkyBlock slayer labels.
 */
public final class HologramScanner {
	private static final double HOLOGRAM_MAX_HORIZONTAL_DIST_SQR = 1.6 * 1.6;
	private static final double HOLOGRAM_MIN_Y_OFFSET = -0.25;
	private static final double HOLOGRAM_MAX_Y_OFFSET = 3.8;

	private static final Pattern FORMATTING_CODE_PATTERN = Pattern.compile("§[0-9a-fk-or]", Pattern.CASE_INSENSITIVE);
	private static final Pattern DOWNED_HP_PATTERN = Pattern.compile("\\b0/8m", Pattern.CASE_INSENSITIVE);
	private static final Pattern BOSS_HP_PATTERN = Pattern.compile(
			"packmaster\\s+soul\\s+([0-9]+(?:\\.[0-9]+)?)([km])?/([0-9]+(?:\\.[0-9]+)?)([km])?",
			Pattern.CASE_INSENSITIVE
	);

	private HologramScanner() {
	}

	public static Map<Integer, StringBuilder> matchHologramsToWolves(ClientLevel level, AABB scanBox, List<Wolf> wolves) {
		Map<Integer, StringBuilder> labels = new HashMap<>();

		List<ArmorStand> armorStands = level.getEntitiesOfClass(ArmorStand.class, scanBox, Entity::isAlive);
		for (ArmorStand stand : armorStands) {
			Component name = stand.getCustomName();
			if (name == null) {
				continue;
			}
			String clean = stripFormatting(name.getString());
			if (!clean.isEmpty()) {
				attachHologramToClosestWolf(stand.position(), clean, wolves, labels);
			}
		}

		List<Display.TextDisplay> textDisplays = level.getEntitiesOfClass(Display.TextDisplay.class, scanBox, Entity::isAlive);
		for (Display.TextDisplay display : textDisplays) {
			Component text = display.getText();
			if (text == null) {
				continue;
			}
			String clean = stripFormatting(text.getString());
			if (!clean.isEmpty()) {
				attachHologramToClosestWolf(display.position(), clean, wolves, labels);
			}
		}

		return labels;
	}

	public static String getCombinedLabel(Wolf wolf, Map<Integer, StringBuilder> wolfLabels) {
		StringBuilder sb = new StringBuilder();
		Component ownName = wolf.getCustomName();
		if (ownName != null) {
			String cleanOwn = stripFormatting(ownName.getString());
			if (!cleanOwn.isEmpty()) {
				sb.append(cleanOwn);
			}
		}
		StringBuilder holo = wolfLabels.get(wolf.getId());
		if (holo != null && !holo.isEmpty()) {
			if (!sb.isEmpty()) {
				sb.append(' ');
			}
			sb.append(holo);
		}
		return sb.toString().trim();
	}

	public static double parseBossHpRatio(String label) {
		if (label == null || label.isEmpty()) {
			return -1.0;
		}
		Matcher m = BOSS_HP_PATTERN.matcher(label);
		if (!m.find()) {
			return -1.0;
		}
		try {
			double cur = Double.parseDouble(m.group(1)) * parseMetricSuffix(m.group(2));
			double max = Double.parseDouble(m.group(3)) * parseMetricSuffix(m.group(4));
			if (max <= 0.0) {
				return -1.0;
			}
			return Math.clamp(cur / max, 0.0, 1.0);
		} catch (NumberFormatException e) {
			return -1.0;
		}
	}

	public static boolean isPackmasterBossLabel(String lower) {
		return lower.contains("packmaster soul") || lower.contains("sven packmaster");
	}

	public static boolean isDownedHpLabel(String label) {
		return DOWNED_HP_PATTERN.matcher(label).find();
	}

	public static boolean isNonSlayerMobLabel(String lower) {
		return lower.contains("restless spirit")
				|| lower.contains("pack spirit")
				|| lower.contains("howling spirit")
				|| lower.contains("soul of the alpha")
				|| lower.contains("old wolf")
				|| lower.contains("sven pup");
	}

	public static ChiefType parseChiefType(String lower) {
		if (lower.isEmpty()) {
			return null;
		}
		if (lower.contains("explosive wolf") || (lower.contains("explosive") && lower.contains("chief"))) {
			return ChiefType.EXPLOSIVE;
		}
		if (lower.contains("warrior wolf") || (lower.contains("warrior") && lower.contains("chief"))) {
			return ChiefType.WARRIOR;
		}
		if (lower.contains("ranger wolf") || (lower.contains("ranger") && lower.contains("chief"))) {
			return ChiefType.RANGER;
		}
		if (lower.contains("howling wolf") || (lower.contains("howling") && lower.contains("chief"))) {
			return ChiefType.HOWLING;
		}
		return null;
	}

	public static String stripFormatting(String raw) {
		return FORMATTING_CODE_PATTERN.matcher(raw).replaceAll("").trim();
	}

	private static void attachHologramToClosestWolf(
			Vec3 holoPos,
			String text,
			List<Wolf> wolves,
			Map<Integer, StringBuilder> labels
	) {
		Wolf bestWolf = null;
		double bestDistSqr = Double.MAX_VALUE;

		for (Wolf wolf : wolves) {
			double dy = holoPos.y - wolf.getY();
			if (dy < HOLOGRAM_MIN_Y_OFFSET || dy > HOLOGRAM_MAX_Y_OFFSET) {
				continue;
			}
			double dx = holoPos.x - wolf.getX();
			double dz = holoPos.z - wolf.getZ();
			double horizDistSqr = dx * dx + dz * dz;
			if (horizDistSqr <= HOLOGRAM_MAX_HORIZONTAL_DIST_SQR && horizDistSqr < bestDistSqr) {
				bestDistSqr = horizDistSqr;
				bestWolf = wolf;
			}
		}

		if (bestWolf != null) {
			labels.computeIfAbsent(bestWolf.getId(), k -> new StringBuilder())
					.append(' ')
					.append(text);
		}
	}

	private static double parseMetricSuffix(String suffix) {
		if (suffix == null) {
			return 1.0;
		}
		return switch (suffix.toLowerCase(Locale.ROOT)) {
			case "k" -> 1_000.0;
			case "m" -> 1_000_000.0;
			default -> 1.0;
		};
	}
}
