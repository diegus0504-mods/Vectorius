package net.fabricmc.fabric.api.client.networking.v1;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Only what the test harness of Fabric uses. */
public final class ClientPlayNetworking {
	private ClientPlayNetworking() {
	}

	public static void send(CustomPacketPayload payload) {
		ClientPacketDistributor.sendToServer(payload);
	}
}
