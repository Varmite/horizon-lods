package horizonlods;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Horizon's {@code horizon:lod} channel, protocol version 1 (crates/horizon-client/src/lod_net.rs).
 * One channel carries three messages, told apart by phase and direction.
 */
final class LodPayload {
	private static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("horizon", "lod");

	private LodPayload() {}

	/** Server to client while configuring: what this server serves. Other clients discard it. */
	record Offer(int distance, int inFlight, int perSecond) implements CustomPacketPayload {
		static final Type<Offer> TYPE = new Type<>(CHANNEL);
		static final int VERSION = 1;
		static final StreamCodec<ByteBuf, Offer> CODEC = StreamCodec.of((buf, offer) -> {
			VarInt.write(buf, VERSION);
			VarInt.write(buf, offer.distance);
			VarInt.write(buf, offer.inFlight);
			VarInt.write(buf, offer.perSecond);
		}, buf -> {
			VarInt.read(buf);
			return new Offer(VarInt.read(buf), VarInt.read(buf), VarInt.read(buf));
		});

		@Override
		public Type<Offer> type() { return TYPE; }
	}

	/** Client to server: one tile of 16 x 16 columns, each {@code stride} blocks wide, from block (x, z). */
	record Request(int id, int x, int z, int stride, boolean approximate) implements CustomPacketPayload {
		static final Type<Request> TYPE = new Type<>(CHANNEL);
		static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.of((buf, request) -> {
			VarInt.write(buf, request.id);
			buf.writeInt(request.x);
			buf.writeInt(request.z);
			VarInt.write(buf, request.stride);
			buf.writeBoolean(request.approximate);
		}, buf -> new Request(VarInt.read(buf), buf.readInt(), buf.readInt(), VarInt.read(buf), buf.readBoolean()));

		@Override
		public Type<Request> type() { return TYPE; }

		/** A whole tile that Distant Horizons has a detail level for, within {@code reach} blocks of the player. */
		boolean valid(double playerX, double playerZ, int reach) {
			if (stride < 1 || stride > TileEncoder.MAX_STRIDE || Integer.bitCount(stride) != 1) return false;
			int size = stride * TileEncoder.SIDE;
			if (Math.floorMod(x, size) != 0 || Math.floorMod(z, size) != 0) return false;
			double dx = gap(playerX, x, size);
			double dz = gap(playerZ, z, size);
			return dx * dx + dz * dz <= (double) reach * reach;
		}

		private static double gap(double at, int low, int size) {
			return Math.max(0, Math.max(low - at, at - low - size));
		}
	}

	/** Server to client: the request's id, then the tile as {@link TileEncoder} wrote it. */
	record Reply(int id, byte[] tile) implements CustomPacketPayload {
		static final Type<Reply> TYPE = new Type<>(CHANNEL);
		static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.of((buf, reply) -> {
			VarInt.write(buf, reply.id);
			buf.writeBytes(reply.tile);
		}, buf -> {
			int id = VarInt.read(buf);
			byte[] tile = new byte[buf.readableBytes()];
			buf.readBytes(tile);
			return new Reply(id, tile);
		});

		@Override
		public Type<Reply> type() { return TYPE; }
	}
}
