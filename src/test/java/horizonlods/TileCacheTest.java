package horizonlods;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class TileCacheTest {
	private static byte[][] tiles(int bytes) { return new byte[][] {new byte[bytes], null}; }

	@Test
	void aSectionChangedWhileItLoadsIsLoadedAgain() {
		var cache = new TileCache<Integer>(1 << 20);
		var slow = new CompletableFuture<byte[][]>();
		var first = cache.get(1, () -> slow);
		assertSame(first, cache.get(1, () -> { throw new AssertionError("loaded twice"); }));
		cache.invalidate(1);
		slow.complete(tiles(10));
		assertTrue(first.isDone());
		assertEquals(0, cache.bytes());
		byte[][] fresh = tiles(20);
		assertSame(fresh, cache.get(1, () -> CompletableFuture.completedFuture(fresh)).join());
	}

	@Test
	void theOldestGoPastTheLimitAndFailuresAreNotKept() {
		var cache = new TileCache<Integer>(3000);
		for (int i = 0; i < 10; i++) cache.get(i, () -> CompletableFuture.completedFuture(tiles(1000)));
		assertEquals(2 * 1256, cache.bytes());
		cache.invalidate(9);
		cache.invalidate(0);
		assertEquals(1256, cache.bytes());
		assertTrue(cache.get(20, () -> { throw new IllegalStateException(); }).isCompletedExceptionally());
		assertEquals(null, cache.get(21, () -> CompletableFuture.completedFuture(null)).join());
		assertEquals(1256, cache.bytes());
		assertSame(3, cache.get(20, () -> CompletableFuture.completedFuture(new byte[3][])).join().length);
	}
}
