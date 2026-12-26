package net.fabricmc.fabric.impl.client.gametest;

import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;
import net.fabricmc.fabric.impl.client.gametest.util.GameTestSyncPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Replaces the class of the same name in the harness of Fabric, which registers its packet with the API of Fabric. */
@Mod(value = "vectorius_gametest", dist = Dist.CLIENT)
public final class FabricClientGameTestImpl {
	public static final String MOD_ID = "fabric-client-gametest-api-v1";

	public FabricClientGameTestImpl(IEventBus bus) {
		bus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("1").playBidirectional(GameTestSyncPayload.TYPE, GameTestSyncPayload.CODEC,
				(_, _) -> ThreadingImpl.networkSyncReceived = true, (_, _) -> ThreadingImpl.networkSyncReceived = true));
	}
}
