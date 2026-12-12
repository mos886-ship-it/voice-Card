package com.example.voiceai.talkcore

/** Shared labels describe the actual input, not which screen opened the record. */
object RecordPresentation {
    fun detailTitle(isMeal: Boolean) = if (isMeal) "餐點詳情" else "錄音詳情"
    fun nutritionSource(hasPhotos: Boolean, hasSpeech: Boolean) = when {
        hasPhotos && hasSpeech -> "AI 依照片與口述估算，僅供參考"
        hasPhotos -> "AI 依照片估算，僅供參考"
        hasSpeech -> "AI 依口述估算，僅供參考"
        else -> "AI 依提供資料估算，僅供參考"
    }
}
