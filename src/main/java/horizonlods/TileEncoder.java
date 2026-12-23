package horizonlods;

import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.minecraft.network.VarInt;

/**
 * Turns one Distant Horizons section (64 x 64 columns) into Horizon tiles (16 x 16 columns).
 * Terrain no one can see from outside is collapsed into one span, which keeps a tile at a few KB.
 */
final class TileEncoder {
	static final int SIDE = 16;
	/** Columns on a section's side, and tiles on it. */
	static final int WIDTH = 64;
	static final int TILES = WIDTH / SIDE;
	/** Distant Horizons' coarsest section has columns 2^8 blocks wide. */
	static final int MAX_STRIDE = 256;
	static final byte[] REFUSED = {1};

	/** A block Horizon does not draw in far terrain (air, flowers, torches). */
	static final int SKIP = -1;

	// The client rejects tiles past these limits (lod_net.rs).
	private static final int MAX_SPANS = 16 * 1024;
	private static final int MAX_BIOMES = 256;
	private static final int MAX_REPLY = 512 * 1024;
	private static final int VARINT_MAX = 5;

	/** What each id of a section's block/biome mapping is to Horizon. */
	record Palette(int[] states, boolean[] opaque, boolean[] fluid, int[] emission, String[] biomes) {}

	private final LongArrayList[] columns;
	private final Palette palette;
	private final int minY;
	private final boolean skyLight;
	/** The lowest height (relative to minY) seen from outside through each column itself. */
	private final int[] open = new int[WIDTH * WIDTH];

	// One column's spans, top to bottom; reused.
	private int[] tops = new int[64];
	private int[] bottoms = new int[64];
	private int[] ids = new int[64];
	private int[] lights = new int[64];
	private int count;

	TileEncoder(LongArrayList[] columns, Palette palette, int minY, boolean skyLight) {
		this.columns = columns;
		this.palette = palette;
		this.minY = minY;
		this.skyLight = skyLight;
		for (int i = 0; i < open.length; i++) open[i] = openDownTo(columns[i]);
	}

	private int openDownTo(LongArrayList column) {
		int lowest = Integer.MAX_VALUE;
		boolean covered = false;
		for (int i = 0; i < column.size(); i++) {
			long point = column.getLong(i);
			if (palette.opaque[FullDataPointUtil.getId(point)]) {
				if (!covered) lowest = FullDataPointUtil.getBottomY(point) + FullDataPointUtil.getHeight(point);
				covered = true;
			} else if (!covered || !skyLight || FullDataPointUtil.getSkyLight(point) > 0) {
				// Lit gaps under a cover are overhangs and cave mouths; dark ones are sealed caves.
				lowest = FullDataPointUtil.getBottomY(point);
			}
		}
		return lowest;
	}

	/** Tile (tileX, tileZ) of the section, as it goes after the request's id. */
	byte[] encode(int tileX, int tileZ) {
		ByteBuf body = Unpooled.buffer(4096);
		int[] biomeIndex = new int[palette.biomes.length];
		Arrays.fill(biomeIndex, -1);
		String[] biomes = new String[MAX_BIOMES];
		int biomeCount = 0;
		int total = 0;

		VarInt.write(body, SIDE * SIDE);
		// Horizon orders columns row by row: x fastest.
		for (int z = tileZ * SIDE; z < (tileZ + 1) * SIDE; z++) {
			for (int x = tileX * SIDE; x < (tileX + 1) * SIDE; x++) {
				collect(x, z);
				total += count;
				if (total > MAX_SPANS) return REFUSED;
				for (int i = 0; i < count; i++) {
					if (biomeIndex[ids[i]] >= 0) continue;
					String name = palette.biomes[ids[i]];
					int at = Arrays.asList(biomes).subList(0, biomeCount).indexOf(name);
					if (at < 0) {
						if (biomeCount == MAX_BIOMES) return REFUSED;
						at = biomeCount++;
						biomes[at] = name;
					}
					biomeIndex[ids[i]] = at;
				}
				writeSurface(body, biomeIndex);
				VarInt.write(body, count);
				for (int i = count - 1; i >= 0; i--) {
					body.writeShort(bottoms[i] + minY);
					body.writeShort(tops[i] + minY);
					VarInt.write(body, palette.states[ids[i]]);
					VarInt.write(body, biomeIndex[ids[i]]);
					body.writeShort(lights[i]);
				}
			}
		}

		ByteBuf out = Unpooled.buffer(body.readableBytes() + 256);
		out.writeByte(0);
		VarInt.write(out, biomeCount);
		for (int i = 0; i < biomeCount; i++) {
			byte[] name = biomes[i].getBytes(StandardCharsets.UTF_8);
			VarInt.write(out, name.length);
			out.writeBytes(name);
		}
		out.writeBytes(body);
		if (out.readableBytes() + VARINT_MAX > MAX_REPLY) return REFUSED;
		return Arrays.copyOf(out.array(), out.readableBytes());
	}

	/** The spans of column (x, z), top to bottom, with what is hidden collapsed. */
	private void collect(int x, int z) {
		count = 0;
		int hidden = open[index(x, z)];
		if (x > 0) hidden = Math.min(hidden, open[index(x - 1, z)]);
		if (x < WIDTH - 1) hidden = Math.min(hidden, open[index(x + 1, z)]);
		if (z > 0) hidden = Math.min(hidden, open[index(x, z - 1)]);
		if (z < WIDTH - 1) hidden = Math.min(hidden, open[index(x, z + 1)]);

		LongArrayList column = columns[index(x, z)];
		int fillerThickness = 0;
		boolean filling = false;
		for (int i = 0; i < column.size(); i++) {
			long point = column.getLong(i);
			int id = FullDataPointUtil.getId(point);
			int height = FullDataPointUtil.getHeight(point);
			if (palette.states[id] == SKIP || height == 0) continue;
			int bottom = FullDataPointUtil.getBottomY(point);
			int top = bottom + height;
			int light = FullDataPointUtil.getSkyLight(point) << 4
					| Math.max(FullDataPointUtil.getBlockLight(point), palette.emission[id]) << 12;

			if (filling) {
				int last = count - 1;
				bottoms[last] = bottom;
				if (height > fillerThickness) {
					fillerThickness = height;
					ids[last] = id;
				}
				continue;
			}
			// The surface itself is always its own span.
			if (count > 0 && top <= hidden) {
				filling = true;
				fillerThickness = height;
			}
			int last = count - 1;
			if (!filling && count > 0 && bottoms[last] == top && lights[last] == light
					&& palette.states[ids[last]] == palette.states[id]
					&& palette.biomes[ids[last]].equals(palette.biomes[id])) {
				bottoms[last] = bottom;
			} else {
				add(top, bottom, id, light);
			}
		}
	}

	private void add(int top, int bottom, int id, int light) {
		if (count == tops.length) {
			tops = Arrays.copyOf(tops, count * 2);
			bottoms = Arrays.copyOf(bottoms, count * 2);
			ids = Arrays.copyOf(ids, count * 2);
			lights = Arrays.copyOf(lights, count * 2);
		}
		tops[count] = top;
		bottoms[count] = bottom;
		ids[count] = id;
		lights[count++] = light;
	}

	/** The top solid face, and the fluid over it if there is one. */
	private void writeSurface(ByteBuf body, int[] biomeIndex) {
		body.writeBoolean(count > 0);
		if (count == 0) return;
		int solid = 0;
		while (solid < count && palette.fluid[ids[solid]]) solid++;
		// Fluid all the way down stands on air (state 0) at the level's floor.
		body.writeInt((solid < count ? tops[solid] : 0) + minY);
		VarInt.write(body, solid < count ? palette.states[ids[solid]] : 0);
		body.writeBoolean(solid > 0);
		if (solid > 0) {
			body.writeInt(tops[0] + minY);
			VarInt.write(body, palette.states[ids[0]]);
		}
		VarInt.write(body, biomeIndex[ids[Math.min(solid, count - 1)]]);
	}

	/** As FullDataSourceV2.relativePosToIndex. */
	static int index(int x, int z) { return x * WIDTH + z; }
}
