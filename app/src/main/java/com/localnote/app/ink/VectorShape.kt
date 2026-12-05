package com.localnote.app.ink

import com.localnote.app.data.ShapeObjectEntity
import com.localnote.app.domain.ShapeType
import com.localnote.app.domain.StrokeStyle
import java.nio.ByteBuffer

internal enum class ArrowHead { Open, Filled, None }

internal data class ShapeOptions(
    val fill: Boolean = false,
    val constrain: Boolean = false,
    val dashed: Boolean = false,
    val doubleHead: Boolean = false,
    val head: ArrowHead = ArrowHead.Open,
)

internal data class VectorShape(
    val id: String,
    val pageId: String,
    val type: ShapeType,
    val points: List<InkPoint>,
    val style: StrokeStyle,
    val fillColor: Int?,
    val options: ShapeOptions,
) {
    val closed get() = type != ShapeType.Arrow && type != ShapeType.Line

    fun entity(): ShapeObjectEntity {
        val flags = (if (options.dashed) 1 else 0) or (if (options.doubleHead) 2 else 0)
        val geometry = ByteBuffer.allocate(2 + points.size * 8)
            .put(flags.toByte()).put(options.head.ordinal.toByte())
        points.forEach { geometry.putFloat(it.x).putFloat(it.y) }
        return ShapeObjectEntity(id, pageId, type, geometry.array(), style, fillColor)
    }

    companion object {
        fun create(page: String, shape: RecognizedShape, style: StrokeStyle, options: ShapeOptions, id: String): VectorShape {
            val fill = if (options.fill) (style.color and 0xffffff) or 0x38000000 else null
            return VectorShape(id, page, shape.type, shape.outline, style, fill, options)
        }

        fun from(entity: ShapeObjectEntity): VectorShape {
            require(entity.geometry.size in 18..514 && (entity.geometry.size - 2) % 8 == 0)
            val buffer = ByteBuffer.wrap(entity.geometry)
            val flags = buffer.get().toInt()
            val head = ArrowHead.entries[buffer.get().toInt()]
            val points = List(buffer.remaining() / 8) { InkPoint(buffer.float, buffer.float) }
            require(points.all { it.x.isFinite() && it.y.isFinite() })
            return VectorShape(
                entity.id, entity.pageId, entity.type, points, entity.strokeStyle, entity.fillColor,
                ShapeOptions(dashed = flags and 1 != 0, doubleHead = flags and 2 != 0, head = head),
            )
        }
    }
}
