package com.example.voiceai.talkcore

/** 群組佈告欄與群組頁抽籤（W7）。權限都經 GroupContext.of（必須是群組目前成員）。 */

/** 群組頁抽籤的資料；不是成員丟 IllegalArgumentException。 */
fun V2Workspace.groupDraw(group: Int, actor: Int): DrawDetail {
    GroupContext.of(this,group,actor,0)
    val stored = groupModules[group]?.get(GroupDrawModule.id) ?: return GroupDrawModule.empty()
    return GroupDrawModule.decode(stored.detail,stored.version)
}

/**
 * 群組頁抽籤：經 GroupDrawModule 規則；這一步讓某一筆揭曉時，用 describe 產生的文字加一則群組佈告（作者＝大D）。
 * seed 請用 SecureRandom。
 */
fun V2Workspace.groupDraw(group: Int, actor: Int, action: DrawAction, now: Long, describe: (DrawRound) -> String): V2Workspace {
    val ctx = GroupContext.of(this,group,actor,now)
    val before = groupDraw(group,actor)
    val after = GroupDrawModule.apply(before,action,ctx)
    val revealed = after.rounds.count { it.revealed } > before.rounds.count { it.revealed }
    val modules = groupModules + (group to (groupModules[group].orEmpty() + (GroupDrawModule.id to StoredModule.of(GroupDrawModule,after))))
    val next = copy(groupModules = modules)
    return if (revealed) next.post(group,0,describe(after.rounds.last()),now) else next
}

/** 群組佈告（置頂在前，其餘新的在前）；不是成員丟 IllegalArgumentException。 */
fun V2Workspace.posts(group: Int, actor: Int): List<V2Post> {
    GroupContext.of(this,group,actor,0)
    return groupPosts[group].orEmpty().sortedWith(compareByDescending<V2Post> { it.pinned }.thenByDescending { it.id })
}

internal fun V2Workspace.post(group: Int, author: Int, text: String, now: Long, photos: List<String> = emptyList()): V2Workspace {
    val list = groupPosts[group].orEmpty()
    val p = V2Post((list.maxOfOrNull { it.id } ?: 0)+1,author,text.trim().take(2000),now,photos=photos.toList())
    require(p.text.isNotEmpty())
    return copy(groupPosts = groupPosts + (group to list + p))
}

/** 佈告欄發文：群組任何成員。 */
fun V2Workspace.postToGroup(group: Int, actor: Int, text: String, now: Long, photos: List<String> = emptyList()): V2Workspace {
    require(photos.size <= 3 && photos.all { it.matches(Regex("[a-f0-9]{32}")) })
    GroupContext.of(this,group,actor,now)
    require(text.isNotBlank() && text.length <= 2000)
    return post(group,actor,text,now,photos)
}

/** 置頂或取消置頂：群主、管理者。 */
fun V2Workspace.pinPost(group: Int, actor: Int, id: Int, pinned: Boolean): V2Workspace {
    GroupContext.of(this,group,actor,0)
    require(groups.single { it.id == group }.manages(actor)) { "cannot pin" }
    val list = groupPosts[group].orEmpty()
    require(list.any { it.id == id })
    return copy(groupPosts = groupPosts + (group to list.map { if (it.id == id) it.copy(pinned = pinned) else it }))
}

/** 刪文：自己的貼文本人可刪；別人的（含大D 的）只有群主、管理者能刪。 */
fun V2Workspace.deletePost(group: Int, actor: Int, id: Int): V2Workspace {
    GroupContext.of(this,group,actor,0)
    val list = groupPosts[group].orEmpty()
    val p = requireNotNull(list.singleOrNull { it.id == id }) { "no post" }
    require(p.author == actor || groups.single { it.id == group }.manages(actor)) { "cannot delete" }
    return copy(groupPosts = groupPosts + (group to list.filter { it.id != id }))
}
