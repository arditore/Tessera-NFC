package app.tessera.core.database

import app.tessera.core.model.TagSnapshot
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** TagSnapshot <-> JSON bytes, tolerant of fields added or removed by later versions. */
internal object SnapshotCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        // Several payload and technology classes have a property called "type".
        classDiscriminator = "#class"
    }

    fun encode(snapshot: TagSnapshot): ByteArray = json.encodeToString(TagSnapshot.serializer(), snapshot).encodeToByteArray()

    fun decode(bytes: ByteArray): TagSnapshot? = try {
        json.decodeFromString(TagSnapshot.serializer(), bytes.decodeToString())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
