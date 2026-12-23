package horizonlods;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.data.MappingData;
import com.viaversion.viaversion.api.data.Mappings;
import com.viaversion.viaversion.api.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** ViaVersion's own block state tables, which it applies to chunks but not to mods' packets. Only loaded with it. */
final class ViaStates {
	/** Stone's id in every version since 1.13. */
	private static final int STONE = 1;

	static ClientVersion of(UUID player) {
		UserConnection connection = Via.getAPI().getConnection(player);
		if (connection == null) return new ClientVersion(0, id -> id);
		List<Mappings> steps = new ArrayList<>();
		// From the server's version to the client's, as clientbound packets go.
		for (Protocol<?, ?, ?, ?> protocol : connection.getProtocolInfo().getPipeline().reversedPipes()) {
			MappingData data = protocol.getMappingData();
			if (data != null && data.getBlockStateMappings() != null) steps.add(data.getBlockStateMappings());
		}
		return new ClientVersion(connection.getProtocolInfo().protocolVersion().getVersion(), id -> {
			for (Mappings step : steps) {
				id = step.getNewId(id);
				// No match in that version: the client would drop the whole tile, or show a hole.
				if (id <= 0) return STONE;
			}
			return id;
		});
	}
}
