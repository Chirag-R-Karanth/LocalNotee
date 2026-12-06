package com.localnote.app.study

import org.json.JSONArray
import org.json.JSONObject

internal object StudyJson {
    const val MAX_BYTES = 1_048_576
    private const val MAX_ITEMS = 500

    fun decode(source: String?, local: Boolean = true): StudyContent {
        if (source == null && local) return StudyContent()
        require(source != null && source.length <= MAX_BYTES) { "Study JSON is too large." }
        val data = if (local) JSONObject(source) else readStrictJson(source)
        data.keysOnly("version", "flashcards", "quiz", "mindMap")
        require(data.opt("version") == 1) { "version must be the integer 1." }
        require(local || data.has("flashcards") || data.has("quiz") || data.has("mindMap")) {
            "Add flashcards, quiz, or mindMap."
        }
        val cards = data.objects("flashcards").map { card ->
            if (local) card.keysOnly("id", "front", "back", "deck", "schedule", "image")
            else card.keysOnly("front", "back", "deck")
            val basic = Flashcard(card.text("front"), card.text("back"), deck = card.optionalText("deck", 120) ?: "Default")
            if (!local) basic else basic.copy(
                id = card.text("id", 80),
                image = card.optionalText("image", 100)?.also {
                    require(it.matches(Regex("[0-9a-f-]{36}[.]png"))) { "Invalid flashcard image." }
                },
                schedule = card.optJSONObject("schedule")?.let { schedule ->
                    Schedule(schedule.getDouble("stability"), schedule.getDouble("difficulty"),
                        schedule.getLong("reviewedAt"), schedule.getLong("dueAt"))
                },
            )
        }
        val quiz = data.objects("quiz").map { question ->
            question.keysOnly("prompt", "choices", "answer")
            val answers = question.array("choices", 6).let { array ->
                List(array.length()) { i -> textValue(array.opt(i), "choice", 1000) }
            }
            val answer = question.text("answer", 1000)
            require(answers.isEmpty() || answers.size >= 2 && answers.distinct().size == answers.size && answer in answers) {
                "Multiple-choice questions need 2–6 unique choices and an answer that matches a choice."
            }
            QuizItem(question.text("prompt"), answers, answer)
        }
        var remainingNodes = MAX_ITEMS
        fun readNode(node: JSONObject, depth: Int): MindNode {
            require(depth <= 20 && remainingNodes-- > 0) { "Mind map exceeds 500 nodes or 20 levels." }
            if (local) node.keysOnly("label", "children", "color", "x", "y")
            else node.keysOnly("label", "children")
            return MindNode(node.text("label", 250), node.objects("children").map { readNode(it, depth + 1) },
                node.optInt("color", 0xff365a85.toInt()), node.optDouble("x", 0.0).toFloat(),
                node.optDouble("y", 0.0).toFloat())
        }
        val root = if (!data.has("mindMap")) null else readNode(data.getJSONObject("mindMap"), 1)
        return StudyContent(cards, quiz, root)
    }

    fun encode(content: StudyContent): String {
        fun makeNode(node: MindNode): JSONObject = JSONObject().put("label", node.label)
            .put("children", JSONArray(node.children.map(::makeNode)))
            .put("color", node.color).put("x", node.x.toDouble()).put("y", node.y.toDouble())

        val data = JSONObject().put("version", 1)
        data.put("flashcards", JSONArray(content.flashcards.map { card ->
            JSONObject().put("id", card.id).put("front", card.front).put("back", card.back)
                .put("deck", card.deck).put("image", card.image)
                .put("schedule", card.schedule?.let {
                    JSONObject().put("stability", it.stability).put("difficulty", it.difficulty)
                        .put("reviewedAt", it.reviewedAt).put("dueAt", it.dueAt)
                })
        }))
        data.put("quiz", JSONArray(content.quiz.map {
            JSONObject().put("prompt", it.prompt).put("choices", JSONArray(it.choices)).put("answer", it.answer)
        }))
        content.mindMap?.let { data.put("mindMap", makeNode(it)) }
        return data.toString().also { require(it.length <= MAX_BYTES) { "Study material has reached the size limit." } }
    }

    private fun JSONObject.keysOnly(vararg allowed: String) {
        keys().forEach { require(it in allowed) { "Unknown field: $it." } }
    }

    private fun JSONObject.array(key: String, limit: Int = MAX_ITEMS): JSONArray {
        if (!has(key)) return JSONArray()
        val array = opt(key)
        require(array is JSONArray && array.length() <= limit) { "$key must be an array with at most $limit entries." }
        return array
    }

    private fun JSONObject.objects(key: String): List<JSONObject> = array(key).let { array ->
        List(array.length()) { index ->
            requireNotNull(array.optJSONObject(index)) { "$key entry ${index + 1} must be an object." }
        }
    }

    private fun JSONObject.text(key: String, limit: Int = 4000) = textValue(opt(key), key, limit)

    private fun JSONObject.optionalText(key: String, limit: Int) = if (has(key)) text(key, limit) else null

    private fun textValue(value: Any?, key: String, limit: Int): String {
        require(value is String && value.isNotBlank() && value.length <= limit) {
            "$key must contain 1–$limit characters."
        }
        return value.trim()
    }
}
