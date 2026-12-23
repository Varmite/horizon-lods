package horizonlods;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntUnaryOperator;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

/** The block state ids of a player's Minecraft version, which ViaVersion lets differ from the server's. */
// shortcut: only sees ViaVersion on this server, not on a proxy; ask the proxy for the version when one is used.
record ClientVersion(int protocol, IntUnaryOperator states) {
	private static final boolean VIA = FabricLoader.getInstance().isModLoaded("viaversion");
	/** Every version seen: tiles are cached for each. */
	static final ConcurrentHashMap<Integer, ClientVersion> KNOWN = new ConcurrentHashMap<>();

	static ClientVersion of(ServerPlayer player) {
		ClientVersion version = VIA ? ViaStates.of(player.getUUID()) : new ClientVersion(0, id -> id);
		ClientVersion known = KNOWN.putIfAbsent(version.protocol, version);
		return known == null ? version : known;
	}
}
