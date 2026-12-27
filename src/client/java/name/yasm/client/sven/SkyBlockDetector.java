package name.yasm.client.sven;

import java.util.Locale;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Read-only scoreboard inspection to stay idle on Hypixel SkyBlock
 * when no Sven Packmaster boss is currently spawned.
 */
public final class SkyBlockDetector {
	private SkyBlockDetector() {
	}

	public static boolean isSkyBlockWithoutSvenBoss(ClientLevel level) {
		Scoreboard scoreboard = level.getScoreboard();
		Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebar == null) {
			return false;
		}
		String title = HologramScanner.stripFormatting(sidebar.getDisplayName().getString()).toLowerCase(Locale.ROOT);
		if (!title.contains("skyblock")) {
			return false;
		}
		boolean sawSvenQuest = false;
		boolean sawSlayBoss = false;
		for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
			if (entry.isHidden()) {
				continue;
			}
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			String line = HologramScanner.stripFormatting(
					PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString()
			).toLowerCase(Locale.ROOT);
			if (line.contains("sven") || line.contains("packmaster")) {
				sawSvenQuest = true;
			}
			if (line.contains("slay the boss")) {
				sawSlayBoss = true;
			}
			if (sawSvenQuest && sawSlayBoss) {
				return false;
			}
		}
		return true;
	}
}
