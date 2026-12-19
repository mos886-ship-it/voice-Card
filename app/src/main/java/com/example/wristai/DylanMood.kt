package com.example.wristai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId

/**
 * 大D 角色狀態（預覽「05 · 讓 App 活著」六態）：
 * 待機（呼吸）／聆聽（歪頭聽你說）／思考（整理時晃動）／提醒（揮翅叫你）／慶祝（跳一下）／休息（夜裡睡覺，提醒也跟著安靜）。
 * 只負責「現在的狀態」，動畫由 Composable 依狀態播放；不新增圖檔、不重畫角色（用既有 v2_* 藍鵲資產加上動作）。
 */
object DylanMood {
    enum class State { IDLE, LISTENING, THINKING, REMINDING, CELEBRATE, REST }

    private val _mood = MutableStateFlow(State.IDLE)
    val mood: StateFlow<State> = _mood

    @Volatile private var listening = false
    @Volatile private var thinking = false
    @Volatile private var reminding = false
    @Volatile private var celebrating = false

    /** 語音記錄中（歪頭專心聽）。 */
    fun listening(on: Boolean) { listening = on; refresh() }

    /** AI 整理／活動與週報整理中（晃動；整理完可慶祝）。 */
    fun thinking(on: Boolean) { thinking = on; refresh() }

    /** 重要事項提醒（例如來電）：揮翅叫人；一般事項不揮翅，等每日摘要（不吵人）。 */
    fun reminding(on: Boolean) { reminding = on; refresh() }

    /** 慶祝：跳一下（約 2.6 秒，動畫播完呼叫 celebrateDone）。 */
    fun celebrate() { celebrating = true; refresh() }
    fun celebrateDone() { celebrating = false; refresh() }

    fun refresh(nowMs: Long = System.currentTimeMillis()) {
        val hour = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).hour
        _mood.value = moodFor(listening, thinking, celebrating, reminding, hour)
    }

    /** 休息時段：夜裡 22:00–05:59（大D 的作息跟家人一樣，提醒跟著安靜）。 */
    fun isNightHour(hour: Int): Boolean = hour >= 22 || hour < 6

    internal fun moodFor(listening: Boolean, thinking: Boolean, celebrating: Boolean, reminding: Boolean, hour: Int): State = when {
        listening -> State.LISTENING
        thinking -> State.THINKING
        celebrating -> State.CELEBRATE
        reminding -> State.REMINDING
        isNightHour(hour) -> State.REST
        else -> State.IDLE
    }

    /** 測試／登出時重設。 */
    fun reset() {
        listening = false; thinking = false; reminding = false; celebrating = false
        _mood.value = State.IDLE
    }
}
