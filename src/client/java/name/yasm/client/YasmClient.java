package name.yasm.client;

import name.yasm.client.config.YasmConfig;
import name.yasm.client.config.YasmConfigScreen;
import name.yasm.client.debug.YasmDebugLogger;
import name.yasm.client.hud.ChiefWarningHud;
import name.yasm.client.sven.ChiefType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

/**
 * Client entrypoint for Yet Another SkyBlock Mod (YASM).
 * Registers HUD elements, client commands, tick/disconnect/shutdown hooks, and loads config.
 */
public final class YasmClient implements ClientModInitializer {
	private boolean openConfigScreenNextTick = false;

	@Override
	public void onInitializeClient() {
		YasmConfig.load();
		SvenTracker tracker = SvenTracker.getInstance();

		HudElementRegistry.addLast(
				Identifier.fromNamespaceAndPath("yasm", "chief_warning"),
				ChiefWarningHud::extractRenderState
		);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(
						ClientCommands.literal("yasm")
								.executes(context -> {
									this.openConfigScreenNextTick = true;
									return 1;
								})
								.then(ClientCommands.literal("debug")
										.executes(context -> {
											tracker.dumpNearbyWolves(context.getSource().getClient());
											return 1;
										}))
								.then(ClientCommands.literal("reset")
										.executes(context -> {
											tracker.clearChiefLockCommand();
											return 1;
										}))
								.then(ClientCommands.literal("test")
										.executes(context -> {
											tracker.triggerTestChief(ChiefType.EXPLOSIVE);
											return 1;
										})
										.then(ClientCommands.literal("explosive").executes(c -> {
											tracker.triggerTestChief(ChiefType.EXPLOSIVE);
											return 1;
										}))
										.then(ClientCommands.literal("warrior").executes(c -> {
											tracker.triggerTestChief(ChiefType.WARRIOR);
											return 1;
										}))
										.then(ClientCommands.literal("ranger").executes(c -> {
											tracker.triggerTestChief(ChiefType.RANGER);
											return 1;
										}))
										.then(ClientCommands.literal("howling").executes(c -> {
											tracker.triggerTestChief(ChiefType.HOWLING);
											return 1;
										}))
										.then(ClientCommands.literal("clear").executes(c -> {
											tracker.triggerTestChief(null);
											return 1;
										})))
				)
		);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (this.openConfigScreenNextTick) {
				this.openConfigScreenNextTick = false;
				client.gui.setScreen(new YasmConfigScreen(null));
			}
			tracker.onEndClientTick(client);
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> tracker.reset());

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			tracker.reset();
			YasmDebugLogger.close();
		});
	}
}
