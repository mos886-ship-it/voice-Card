package com.example.voiceai.talkcore
import kotlin.test.*
class GroupPermissionsTest {
    private val member = TalkMember("a", "A", "en", "AAAA-1111", 0)
    private val group = TalkGroup("local-test", "g", "group", "a", 0, listOf(member, member.copy(id = "b")))
    @Test fun ownerAndMemberHaveDifferentRemovalRights() {
        assertTrue(GroupPermissions.of(group, "a").removeOthers)
        assertFalse(GroupPermissions.of(group, "b").removeOthers)
        assertTrue(GroupPermissions.of(group, "b").editName)
        assertFalse(GroupPermissions.of(group, "outsider").editName)
        assertFalse(GroupPermissions.of(group, null).invite)
    }
    @Test fun directChatAndFullGroupCannotInvite() {
        assertFalse(GroupPermissions.of(group.copy(dm = true), "a").editName)
        assertFalse(GroupPermissions.of(group.copy(members = (1..6).map { member.copy(id = if (it == 1) "a" else "$it") }), "a").invite)
    }
}
