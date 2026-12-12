package com.example.voiceai.talkcore

data class GroupPermissions(val editName: Boolean, val invite: Boolean, val removeOthers: Boolean) {
    companion object {
        /** Preserve existing service policy: members rename/invite; only owner removes. */
        fun of(group: TalkGroup, me: String?): GroupPermissions {
            val member = !group.dm && me != null && group.members.any { it.id == me }
            return GroupPermissions(member, member && group.members.size + group.invited.size < 6, member && group.owner == me)
        }
    }
}
