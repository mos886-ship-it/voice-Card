package com.example.voiceai.talkcore

/*
 * iOS 用的 V2 入口（Mac Claude，2026-12-14）。
 * Kotlin/Native 沒標 @Throws 的函式丟例外時，iOS App 會直接結束；Android 的畫面靠 try/catch 顯示「未儲存」。
 * 這裡只是轉呼叫原本的函式並標 @Throws，Swift 端就能用 do/try 接住。規則不寫在這裡，也不改其他檔案。
 * iOS 用到新的工作區動作時，在這裡加一行轉呼叫。
 */

@Throws(Exception::class)
fun V2Store.loadChecked(): V2Workspace = load()

@Throws(Exception::class)
fun V2Store.saveChecked(base: V2Workspace, next: V2Workspace): V2Workspace = save(base, next)
