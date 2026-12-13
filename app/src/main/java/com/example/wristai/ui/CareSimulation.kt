package com.example.wristai.ui

import com.example.voiceai.talkcore.*

/** Scripted appointment fixture. No medical information is transmitted. */
data class CareSimulation(val state:V2Workspace=sample()) {
    val event get()=state.events.single()
    val detail get()=state.data(1,1,false,CareModule)
    val ahead get()=requireNotNull(detail.ahead)
    val waitMinutes get()=ahead*4
    fun advance():CareSimulation {
        if(ahead==0)return this
        val q=requireNotNull(detail.queue)
        return withAction(CareAction.Queue(q.number,minOf(q.current+3,q.number)))
    }
    fun voice():CareSimulation {
        if(detail.orders.isNotEmpty())return this
        return withAction(CareAction.AddOrder("醫囑整理先給你確認，確認後才同步家庭群；健康資料不自動公開。",OrderSource.AI))
    }
    fun ask():CareSimulation {
        val n=detail.notes.size
        return if(n>=questions.size)this else withAction(CareAction.Note(questions[n]))
    }
    private fun withAction(action:CareAction)=copy(state=state.act(1,1,false,action,0))
    fun check(item:Int)=copy(state=state.check(1,1,item))
    companion object {
        private val questions=listOf("晚上偶爾腳踝腫，是藥的副作用嗎？","血壓藥可以改早上一次吃完嗎？",
            "最近睡眠比較淺，跟藥有關嗎？","下次回診可以順便抽血檢查嗎？")
        private fun sample():V2Workspace {
            val users=(1..4).toSet()
            val detail=CareDetail(companions=setOf(1),queue=CareQueue(28,19,0),notes=questions.take(2),
                duties=mapOf(1 to "你 · 陪診＋記錄醫囑",2 to "妹妹 · 領藥",3 to "爸爸 · 開車接送",4 to "小芬 · 在家顧阿嬤"),
                meds=listOf(CareMed("Amlodipine 5mg","降血壓 · 每天 1 顆","早餐後"),
                    CareMed("Aspirin 100mg","抗血小板 · 每天 1 顆","早餐後"),
                    CareMed("Atorvastatin 10mg","降膽固醇 · 每天 1 顆","睡前")))
            val event=V2Event(1,1,1,"care","媽媽回診",0,"3 樓 12 診",1,4,users,
                checklist=listOf("健保卡","藥袋（目前用藥）","血壓紀錄本","回診單"),checked=setOf(0,1),
                data=StoredModule.of(CareModule,detail))
            return V2Workspace(next=2,groups=listOf(V2Group(1,"我們這一家",1,users,expires=Long.MAX_VALUE)),events=listOf(event))
        }
    }
}
