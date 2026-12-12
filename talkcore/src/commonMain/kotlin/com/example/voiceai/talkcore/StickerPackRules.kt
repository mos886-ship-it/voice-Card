package com.example.voiceai.talkcore

import kotlinx.serialization.json.*

data class StickerImportItem(val id: String, val file: String, val label: String)
data class StickerImportManifest(val title: String, val stickers: List<StickerImportItem>)

object StickerPackRules {
    const val MAX_COUNT = 32
    const val MAX_SOURCE_BYTES = 10 * 1024 * 1024
    const val MAX_ZIP_BYTES = 40 * 1024 * 1024
    const val MAX_EXPANDED_BYTES = 80 * 1024 * 1024
    fun safePath(path: String): Boolean = path.length in 1..160 && path.split('/').all {
        it.isNotBlank() && it != "." && it != ".." && it.all { c -> c.isLetterOrDigit() || c in "_-." }
    } && !path.startsWith('/') && !path.contains('\\')

    fun parseManifest(value: String): StickerImportManifest {
        require(value.encodeToByteArray().size <= 65536)
        val j = Json.parseToJsonElement(value).jsonObject
        require(j["format"]?.jsonPrimitive?.content == "dylan.sticker-pack")
        require(j["schemaVersion"]?.jsonPrimitive?.int == 1)
        val title = j["title"]!!.jsonPrimitive.content.trim()
        require(title.length in 1..40)
        val items = j["stickers"]!!.jsonArray.map { element ->
            val row = element.jsonObject
            val id = row["id"]!!.jsonPrimitive.content
            val file = row["file"]!!.jsonPrimitive.content
            val label = row["label"]?.jsonPrimitive?.content?.trim().orEmpty()
            require(Regex("[A-Za-z0-9_-]{1,40}").matches(id) && safePath(file))
            require(file.substringAfterLast('.').lowercase() in listOf("png", "jpg", "jpeg") && label.length <= 40)
            StickerImportItem(id, file, label.ifEmpty { id })
        }
        require(items.size in 1..MAX_COUNT)
        require(items.map { it.id.lowercase() }.distinct().size == items.size)
        require(items.map { it.file.lowercase() }.distinct().size == items.size)
        return StickerImportManifest(title, items)
    }

    fun aiPrompt(language: String = "zh"): String = when (language) {
        "en" -> "Create 1–32 separate static chat stickers. Character/style: [fill in]. Expressions/text: [fill in]. Use consistent artwork, true transparent PNG, 512×512, at least 32px margins. Keep the whole character visible. No checkerboard, watermarks, numbering or unauthorized brands. Only use supplied text. Make one preview first. Separate PNG files are enough; JSON is optional. JPEG imports retain backgrounds."
        "ko" -> "정적 채팅 스티커 1~32장을 개별 파일로 제작해 주세요. 캐릭터/스타일: [입력]. 표정/문구: [입력]. 동일한 캐릭터, 실제 투명 PNG, 512×512, 사방 32px 여백을 유지하고 캐릭터를 자르지 마세요. 체크무늬, 워터마크, 번호, 무단 브랜드를 넣지 말고 제공된 문구만 쓰세요. 먼저 1장을 확인한 후 나머지를 제작하세요. 개별 PNG만 있어도 되며 JSON은 선택입니다. JPEG 배경은 자동 제거되지 않습니다."
        else -> """請製作聊天用靜態貼圖。角色與風格：[填入]；表情或短句：[填入]。
每張分別輸出真透明背景 PNG，512×512，四周至少留32像素，勿裁掉角色。
不要畫棋盤格、浮水印、編號或未授權品牌。文字只用我提供的短句。
先做1張確認造型，再以相同角色完成其餘圖片（每包1～32張）。
提供各張獨立PNG即可，不必自行命名或產生JSON；我會在大D的使用者頁匯入。
JPEG也能匯入，但App不會自動去背。"""
    }
}
