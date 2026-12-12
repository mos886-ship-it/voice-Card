package com.example.voiceai.talkcore
import kotlin.test.*

class RecordPresentationTest {
    @Test fun photoAndSpokenMealsDoNotBecomeRecordingDetails() {
        assertEquals("餐點詳情", RecordPresentation.detailTitle(true))
        assertEquals("錄音詳情", RecordPresentation.detailTitle(false))
    }
    @Test fun captionsMatchActualInputsAndHandleLegacyUnknownRecords() {
        assertEquals("AI 依照片估算，僅供參考", RecordPresentation.nutritionSource(true, false))
        assertEquals("AI 依口述估算，僅供參考", RecordPresentation.nutritionSource(false, true))
        assertEquals("AI 依照片與口述估算，僅供參考", RecordPresentation.nutritionSource(true, true))
        assertEquals("AI 依提供資料估算，僅供參考", RecordPresentation.nutritionSource(false, false))
    }
}
