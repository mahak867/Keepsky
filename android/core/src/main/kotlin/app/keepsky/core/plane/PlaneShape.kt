package app.keepsky.core.plane

import app.keepsky.core.model.Aircraft
import java.io.DataInputStream

/** One aircraft type in 3D, as tools/planes/android.py writes it: metres, nose towards -x, up +y, right wing -z. */
class PlaneShape(
    val points: FloatArray, val normals: FloatArray, val uvs: FloatArray,
    /** Three points to a triangle. */
    val corners: IntArray,
    /** Which of [stuff] each triangle is made of. */
    val made: ByteArray,
    val stuff: List<Stuff>,
    /** The paint, as WebP pictures. */
    val pictures: List<ByteArray>,
) {
    /** What a part is made of. Colours are linear light, 0 to 1. */
    class Stuff(val picture: Int, val livery: Boolean, val red: Float, val green: Float, val blue: Float, val metal: Float, val rough: Float, val coat: Float)

    val triangles: Int get() = made.size

    companion object {
        /** The types with a model of their own. */
        val types = setOf("A20N", "A21N", "A319", "A320", "A321", "A359", "A35K", "AT76", "B38M", "B738", "B739", "B77L", "B77W", "B788", "B789", "B78X", "E75L")

        /**
         * The type whose model shows this aircraft, or null. Only true matches: a type with no model of its own isn't
         * shown as another.
         */
        fun typeOf(plane: Aircraft?): String? {
            val code = plane?.typeCode?.trim()?.uppercase().orEmpty()
            if (code.isNotEmpty()) return (if (code == "E75S") "E75L" else code).takeIf { it in types }
            val words = plane?.model.orEmpty().lowercase().replace(Regex("[^a-z0-9]"), "")
            return names.firstOrNull { it.first.matches(words) }?.second
        }

        // As schedules write them: "Airbus A320 NEO", "Boeing 787-9", "Boeing 737-800 (winglets)", "Embraer 175".
        private val names = listOf(
            "a319" to "A319", "a320neo|a32020n|a320251n|a320271n" to "A20N", "a320" to "A320", "a320(200|214|232)" to "A320",
            "a321neo|a321(251n|271n|lr|neolr|xlr|neoxlr)" to "A21N", "a321" to "A321", "a321(200|211|231)" to "A321",
            "a350900" to "A359", "a3501000" to "A35K", "atr72600|atr72212a600" to "AT76", "737max8|7378max|7378" to "B38M",
            "737800" to "B738", "737900|737900er" to "B739", "777200lr" to "B77L", "777300er" to "B77W",
            "7878" to "B788", "7879" to "B789", "78710" to "B78X", "erj175|e175|175|embraer175" to "E75L",
        ).map { (name, type) -> Regex("(airbus|boeing|embraer)?($name)(winglets|sharklets|dreamliner|pax|passenger)?") to type }

        fun read(type: String): PlaneShape? {
            if (type !in types) return null
            val stream = PlaneShape::class.java.getResourceAsStream("/planes/$type.plane") ?: return null
            return DataInputStream(stream.buffered(1 shl 16)).use(::read)
        }

        private fun read(d: DataInputStream): PlaneShape {
            require(d.readInt() == 0x4B504C31) { "Not a plane" }
            val n = d.readUnsignedShort()
            val triangles = d.readInt()
            val made = ByteArray(triangles)
            var at = 0
            val stuff = List(d.readUnsignedShort()) { i ->
                val count = d.readInt()
                made.fill(i.toByte(), at, at + count)
                at += count
                PlaneShape.Stuff(d.readByte().toInt(), d.readByte().toInt() == 1, d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat())
            }
            return PlaneShape(
                FloatArray(n * 3) { d.readShort() / 400f },
                FloatArray(n * 3) { d.readByte() / 127f },
                FloatArray(n * 2) { d.readUnsignedShort() / 65535f },
                IntArray(triangles * 3) { d.readUnsignedShort() }, made, stuff,
                List(d.readUnsignedByte()) { ByteArray(d.readInt()).also(d::readFully) },
            )
        }
    }
}
