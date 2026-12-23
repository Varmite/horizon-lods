package horizonlods;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Encoded sections, least recently used out first. A section being loaded is shared by everyone who asks for it,
 * and one invalidated while it loads is never kept.
 */
final class TileCache<K> {
	/** Rough cost of an entry with no tiles, so refusals count too. */
	private static final int ENTRY_BYTES = 256;

	private final long maxBytes;
	private final LinkedHashMap<K, Entry> entries = new LinkedHashMap<>(256, 0.75f, true);
	private long bytes;

	private static final class Entry {
		final CompletableFuture<byte[][]> tiles = new CompletableFuture<>();
		long bytes;
	}

	TileCache(long maxBytes) { this.maxBytes = maxBytes; }

	/** The 16 tiles of a section; null ones are not generated yet. {@code load} gives null when it could not tell. */
	CompletableFuture<byte[][]> get(K key, Supplier<CompletableFuture<byte[][]>> load) {
		Entry entry;
		synchronized (this) {
			entry = entries.get(key);
			if (entry != null) return entry.tiles;
			// In the map before the load starts: a change saved after that removes it.
			entries.put(key, entry = new Entry());
		}
		Entry loading = entry;
		CompletableFuture<byte[][]> loaded;
		try {
			loaded = load.get();
		} catch (RuntimeException e) {
			loaded = CompletableFuture.failedFuture(e);
		}
		loaded.whenComplete((tiles, error) -> {
			if (tiles == null) invalidate(key, loading);
			else loaded(key, loading, tiles);
			if (error != null) loading.tiles.completeExceptionally(error);
			else loading.tiles.complete(tiles);
		});
		return entry.tiles;
	}

	private synchronized void loaded(K key, Entry entry, byte[][] tiles) {
		if (entries.get(key) != entry) return;
		entry.bytes = ENTRY_BYTES;
		for (byte[] tile : tiles) if (tile != null) entry.bytes += tile.length;
		bytes += entry.bytes;
		var oldest = entries.entrySet().iterator();
		while (bytes > maxBytes && oldest.hasNext()) {
			Map.Entry<K, Entry> next = oldest.next();
			// Entries still loading hold no bytes, and dropping them would load them twice.
			if (next.getValue().bytes == 0) continue;
			bytes -= next.getValue().bytes;
			oldest.remove();
		}
	}

	synchronized void invalidate(K key) {
		Entry entry = entries.remove(key);
		if (entry != null) bytes -= entry.bytes;
	}

	private synchronized void invalidate(K key, Entry entry) {
		if (entries.get(key) == entry) invalidate(key);
	}

	synchronized void clear() {
		entries.clear();
		bytes = 0;
	}

	synchronized long bytes() { return bytes; }
}
