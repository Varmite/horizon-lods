package horizonlods;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.VarInt;
import org.junit.jupiter.api.Test;

class TileEncoderTest {
	private static final int AIR = 0, GRASS = 1, STONE = 2, WATER = 3, FLOWER = 4, DIRT = 5;
	private static final int MIN_Y = -64;
	private static final TileEncoder.Palette PALETTE = new TileEncoder.Palette(
			new int[] {TileEncoder.SKIP, 9, 1, 86, TileEncoder.SKIP, 10},
			new boolean[] {false, true, true, false, false, true},
			new boolean[] {false, false, false, true, false, false},
			new int[6],
			new String[] {"minecraft:plains", "minecraft:plains", "minecraft:desert", "minecraft:ocean", "minecraft:plains", "minecraft:plains"});

	record Span(int min, int max, int state, String biome, int light) {}
	record Column(Integer height, Integer water, List<Span> spans) {}

	/** Fails wherever Horizon's decode_reply would reject the tile. */
	private static List<Column> decode(byte[] tile) {
		assertTrue(tile.length <= 512 * 1024);
		ByteBuf in = Unpooled.wrappedBuffer(tile);
		assertEquals(0, in.readByte());
		String[] biomes = new String[VarInt.read(in)];
		for (int i = 0; i < biomes.length; i++) biomes[i] = in.readCharSequence(VarInt.read(in), StandardCharsets.UTF_8).toString();
		assertEquals(256, VarInt.read(in));
		List<Column> columns = new ArrayList<>();
		for (int c = 0; c < 256; c++) {
			Integer height = null, water = null;
			if (in.readBoolean()) {
				height = in.readInt();
				VarInt.read(in);
				if (in.readBoolean()) {
					water = in.readInt();
					VarInt.read(in);
				}
				assertTrue(VarInt.read(in) < biomes.length);
			}
			List<Span> spans = new ArrayList<>();
			int count = VarInt.read(in);
			int floor = -2048;
			for (int i = 0; i < count; i++) {
				int min = in.readShort(), max = in.readShort();
				assertTrue(min >= floor && min < max && max <= 4096, "spans out of order");
				floor = max;
				int state = VarInt.read(in);
				assertTrue(state >= 0);
				spans.add(new Span(min, max, state, biomes[VarInt.read(in)], in.readUnsignedShort()));
			}
			columns.add(new Column(height, water, spans));
		}
		assertEquals(0, in.readableBytes());
		return columns;
	}

	/** Runs from the top down: {id, height, sky light}. */
	private static LongArrayList column(int[]... runs) {
		int bottom = 0;
		for (int[] run : runs) bottom += run[1];
		LongArrayList out = new LongArrayList();
		for (int[] run : runs) {
			bottom -= run[1];
			try {
				out.add(FullDataPointUtil.encode(run[0], run[1], bottom, (byte) 0, (byte) run[2]));
			} catch (Exception e) {
				throw new AssertionError(e);
			}
		}
		return out;
	}

	private static LongArrayList[] section(LongArrayList column) {
		LongArrayList[] columns = new LongArrayList[64 * 64];
		java.util.Arrays.fill(columns, column);
		return columns;
	}

	private static List<Column> encode(LongArrayList[] columns, int tileX, int tileZ) {
		return decode(new TileEncoder(columns, PALETTE, MIN_Y, true).encode(tileX, tileZ));
	}

	@Test
	void hiddenTerrainAndSealedCavesCollapse() {
		var flat = column(new int[] {AIR, 100, 15}, new int[] {FLOWER, 1, 15}, new int[] {GRASS, 1, 15}, new int[] {DIRT, 3, 0},
				new int[] {STONE, 40, 0}, new int[] {AIR, 10, 0}, new int[] {STONE, 73, 0});
		Column got = encode(section(flat), 0, 0).get(0);
		assertEquals(List.of(
				new Span(-64, 62, 1, "minecraft:desert", 0),
				new Span(62, 63, 9, "minecraft:plains", 15 << 4)), got.spans);
		assertEquals(63, got.height);
	}

	@Test
	void whatACliffExposesIsKept() {
		var columns = section(column(new int[] {AIR, 100, 15}, new int[] {GRASS, 1, 15}, new int[] {DIRT, 9, 0}, new int[] {STONE, 90, 0}));
		// A pit beside column (5, 6), down past its dirt.
		columns[TileEncoder.index(6, 6)] = column(new int[] {AIR, 150, 15}, new int[] {STONE, 50, 15});
		Column edge = encode(columns, 0, 0).get(6 * 16 + 5);
		assertEquals(List.of(1, 10, 9), edge.spans.stream().map(Span::state).toList());
	}

	@Test
	void anOverhangKeepsItsGap() {
		var arch = column(new int[] {AIR, 50, 15}, new int[] {STONE, 10, 15}, new int[] {AIR, 20, 7}, new int[] {STONE, 60, 7});
		Column got = encode(section(arch), 1, 2).get(0);
		assertEquals(List.of(new Span(-64, -4, 1, "minecraft:desert", 7 << 4), new Span(16, 26, 1, "minecraft:desert", 15 << 4)), got.spans);
	}

	@Test
	void waterStandsOnItsBed() {
		var sea = column(new int[] {AIR, 50, 15}, new int[] {WATER, 30, 15}, new int[] {STONE, 40, 0});
		Column got = encode(section(sea), 0, 0).get(0);
		assertEquals(-24, got.height);
		assertEquals(6, got.water);
		assertEquals(2, got.spans.size());
	}

	@Test
	void columnsGoRowByRowAndTilesPickTheirPart() {
		var columns = section(column(new int[] {STONE, 10, 15}));
		columns[TileEncoder.index(16 + 3, 32 + 7)] = column(new int[] {STONE, 20, 15});
		assertEquals(-44, encode(columns, 1, 2).get(7 * 16 + 3).height);
		assertEquals(-54, encode(columns, 2, 1).get(7 * 16 + 3).height);
	}

	@Test
	void voidIsAnEmptyTile() {
		for (Column column : encode(section(column(new int[] {AIR, 256, 15})), 3, 3)) {
			assertEquals(new Column(null, null, List.of()), column);
		}
	}

	@Test
	void aTileOverTheClientsLimitIsRefused() {
		int[][] runs = new int[140][];
		for (int i = 0; i < runs.length; i++) runs[i] = new int[] {i % 2 == 0 ? AIR : STONE, 1, 15};
		assertArrayEquals(TileEncoder.REFUSED, new TileEncoder(section(column(runs)), PALETTE, MIN_Y, true).encode(0, 0));
	}

	@Test
	void onlyWholeTilesInReachAreValid() {
		int reach = (64 + 8) * 16;
		assertTrue(new LodPayload.Request(0, 1136, 0, 1, false).valid(8, 8, reach));
		assertFalse(new LodPayload.Request(0, 1168, 0, 1, false).valid(8, 8, reach));
		assertTrue(new LodPayload.Request(0, -1024, 0, 64, false).valid(8, 8, reach));
		for (int stride : new int[] {0, -2, 3, 512, Integer.MIN_VALUE}) {
			assertFalse(new LodPayload.Request(0, 0, 0, stride, false).valid(8, 8, reach));
		}
		assertFalse(new LodPayload.Request(0, 8, 0, 1, false).valid(8, 8, reach));
		assertFalse(new LodPayload.Request(0, Integer.MIN_VALUE, Integer.MIN_VALUE, 256, false).valid(8, 8, reach));
	}

	@Test
	void theOfferIsWhatHorizonReads() {
		ByteBuf buf = Unpooled.buffer();
		LodPayload.Offer.CODEC.encode(buf, new LodPayload.Offer(96, 32, 256));
		byte[] bytes = new byte[buf.readableBytes()];
		buf.readBytes(bytes);
		// The bytes of raising_the_limits_changes_numbers_in_the_offer_not_its_layout in lod_net.rs.
		assertArrayEquals(new byte[] {1, 96, 32, (byte) 0x80, 0x02}, bytes);
	}
}
