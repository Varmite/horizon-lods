package horizonlods;

import com.seibel.distanthorizons.common.wrappers.world.ServerLevelWrapper;
import com.seibel.distanthorizons.core.api.internal.SharedApi;
import com.seibel.distanthorizons.core.config.Config;
import com.seibel.distanthorizons.core.level.AbstractDhServerLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Serves Distant Horizons' LODs to players on the Horizon client. Players with Distant Horizons itself need nothing
 * from here: it serves them on its own once it is on the server.
 */
public final class HorizonLods implements DedicatedServerModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("Horizon LODs");

	/** Horizon's own cap, in chunks. */
	private static final int MAX_DISTANCE = 1024;
	/** How far past the offer a tile may be, in chunks: the player moves while its requests travel. */
	private static final int SLACK = 8;
	/** What Horizon's own server offers: enough for the rate up to 160 ms of ping without delaying game packets. */
	private static final int IN_FLIGHT = 16;
	/**
	 * ViaVersion kicks whoever sends over 200 packets a second for 4 of 7 seconds, and says a client sends up to 90
	 * without this. Both numbers are its defaults.
	 */
	private static final int PER_SECOND = 100;
	/** Requests a connection may bunch together. */
	private static final int BURST = 4 * PER_SECOND;

	/** Both are used on the server thread only. */
	private final Map<ServerLevel, LodLevel> levels = new HashMap<>();
	private final Map<ServerGamePacketListenerImpl, Limits> limits = new HashMap<>();

	private static final class Limits {
		final ClientVersion version;
		final AtomicInteger inFlight = new AtomicInteger();
		double tokens = BURST;
		long at = System.nanoTime();

		Limits(ClientVersion version) { this.version = version; }

		boolean take() {
			long now = System.nanoTime();
			tokens = Math.min(BURST, tokens + (now - at) * 1e-9 * PER_SECOND);
			at = now;
			if (tokens < 1) return false;
			tokens--;
			return true;
		}
	}

	@Override
	public void onInitializeServer() {
		PayloadTypeRegistry.clientboundConfiguration().register(LodPayload.Offer.TYPE, LodPayload.Offer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LodPayload.Reply.TYPE, LodPayload.Reply.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LodPayload.Request.TYPE, LodPayload.Request.CODEC);

		// Horizon calls itself "vanilla" to servers that are not its own, so everyone gets the offer; others discard it.
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) ->
				ServerConfigurationNetworking.send(handler, new LodPayload.Offer(distance(), IN_FLIGHT, PER_SECOND)));
		ServerPlayNetworking.registerGlobalReceiver(LodPayload.Request.TYPE, (request, context) ->
				serve(request, context.player(), context.responseSender()));

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> limits.remove(handler));
		ServerLevelEvents.UNLOAD.register((server, level) -> levels.remove(level));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			levels.clear();
			limits.clear();
			LodLevel.clearCache();
		});
	}

	/** Distant Horizons' own limit for its players, in chunks. */
	private static int distance() {
		return Math.min(MAX_DISTANCE, Config.Server.maxGenerationRequestDistance.get());
	}

	private void serve(LodPayload.Request request, ServerPlayer player, PacketSender sender) {
		Limits limit = limits.computeIfAbsent(player.connection, connection -> {
			LOGGER.info("Serving LODs to {}, who plays on Horizon", player.getScoreboardName());
			return new Limits(ClientVersion.of(player));
		});
		LodLevel level = limit.take() && limit.inFlight.get() < IN_FLIGHT
				&& request.valid(player.getX(), player.getZ(), (distance() + SLACK) * 16) ? level(player.level()) : null;
		if (level == null) {
			sender.sendPacket(new LodPayload.Reply(request.id(), TileEncoder.REFUSED));
			return;
		}
		limit.inFlight.incrementAndGet();
		level.tile(request, limit.version, player.getBlockX(), player.getBlockZ()).whenComplete((tile, error) -> {
			limit.inFlight.decrementAndGet();
			if (error != null) LOGGER.error("Could not make the tile at {}, {} (stride {})", request.x(), request.z(), request.stride(), error);
			// A late tile of a level the player left is harmless: the client has cancelled its request.
			sender.sendPacket(new LodPayload.Reply(request.id(), error == null ? tile : TileEncoder.REFUSED));
		});
	}

	private LodLevel level(ServerLevel level) {
		var world = SharedApi.getAbstractDhWorld();
		if (world == null) return null;
		var wrapper = ServerLevelWrapper.getWrapper(level);
		if (!(world.getLevel(wrapper) instanceof AbstractDhServerLevel dhLevel)) return null;
		var provider = dhLevel.serverside.fullDataFileHandler;
		LodLevel known = levels.get(level);
		if (known == null || known.provider != provider) levels.put(level, known = new LodLevel(provider, wrapper));
		return known;
	}
}
