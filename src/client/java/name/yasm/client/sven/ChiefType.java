package name.yasm.client.sven;

/**
 * The four Phase 1 / Phase 2 Alpha Chiefs in the T5 Sven Packmaster fight.
 */
public enum ChiefType {
	RANGER("Ranger", 0xFF55FF55),
	EXPLOSIVE("Explosive", 0xFFFF5555),
	WARRIOR("Warrior", 0xFFFFAA00),
	HOWLING("Howling", 0xFFFF8800);

	private final String displayName;
	private final int accentColor;

	ChiefType(String displayName, int accentColor) {
		this.displayName = displayName;
		this.accentColor = accentColor;
	}

	public String displayName() {
		return this.displayName;
	}

	public int accentColor() {
		return this.accentColor;
	}
}
