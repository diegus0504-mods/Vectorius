package net.fabricmc.fabric.impl.client.gametest;

/** In Fabric it turns the harness off outside tests; here it only exists in them. */
final class ClientGameTestMixinConfigPlugin {
	static final boolean ENABLED = true;

	private ClientGameTestMixinConfigPlugin() {
	}
}
