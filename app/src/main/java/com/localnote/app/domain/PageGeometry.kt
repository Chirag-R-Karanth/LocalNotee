package com.localnote.app.domain

data class PageRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

enum class PageTemplate { Blank, Lined, Grid, Dot, Cornell }

enum class InkTool { Ballpoint, Fountain, Pencil, Calligraphy, Highlighter }

enum class ShapeType { Line, Arrow, Rectangle, RoundedRectangle, Ellipse, Triangle, Polygon }

data class StrokeStyle(val color: Int, val width: Float, val opacity: Float)

data class TextStyle(val color: Int, val size: Float, @androidx.room.ColumnInfo(defaultValue = "0") val rotation: Float = 0f)
