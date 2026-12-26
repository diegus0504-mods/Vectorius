package net.fabricmc.fabric.impl.client.gametest;

import dev.vectorius.test.TestEntry;
import net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl;
import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;
import net.fabricmc.fabric.impl.client.gametest.util.WindowHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

import java.nio.file.Path;
import java.util.Optional;

/** Replaces the class of the same name in the harness of Fabric, which looks for the tests through its loader. Here there is only one. */
public final class FabricClientGameTestRunner {
	/** Screenshots can be compared with images of the mod under test; ours has none. */
	public static final NoImages currentlyRunningGameTest = new NoImages();

	private FabricClientGameTestRunner() {
	}

	public static void start() {
		// In NeoForge the mods start before the game exists.
		ThreadingImpl.unsafeClientInstance = Minecraft.getInstance();
		((WindowHooks) (Object) Minecraft.getInstance().getWindow()).fabric_focus();
		ThreadingImpl.runTestThread(() -> {
			ClientGameTestContextImpl context = new ClientGameTestContextImpl();
			context.restoreDefaultGameOptions();
			new TestEntry().runTest(context);
			context.getInput().clearKeysDown();
			if (ThreadingImpl.isServerRunning) {
				throw new AssertionError("The test finished with its world still open");
			}
			context.runOnClient(mc -> {
				if (mc.level != null || !(mc.gui.screen() instanceof TitleScreen)) {
					throw new AssertionError("The test did not finish on the title screen but on " + mc.gui.screen());
				}
			});
		});
	}

	public static final class NoImages {
		public NoImages getProvider() {
			return this;
		}

		public Optional<Path> findPath(String file) {
			return Optional.empty();
		}
	}
}
