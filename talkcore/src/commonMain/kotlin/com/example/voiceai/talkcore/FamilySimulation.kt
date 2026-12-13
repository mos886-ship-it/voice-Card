package com.example.voiceai.talkcore

/** Use the same permission check and versioned storage for real sandbox groups and the bundled sample. */
fun V2Workspace.safety(group:Int,actor:Int):SafetyDetail {
    GroupContext.of(this,group,actor,0)
    val stored=groupModules[group]?.get(SafetyModule.id) ?: return SafetyModule.empty()
    require(stored.module==SafetyModule.id)
    return SafetyModule.decode(stored.detail,stored.version)
}

fun V2Workspace.updateSafety(group:Int,actor:Int,action:SafetyAction,now:Long):V2Workspace {
    val ctx=GroupContext.of(this,group,actor,now)
    val next=SafetyModule.apply(safety(group,actor),action,ctx)
    val updated=groupModules[group].orEmpty()+(SafetyModule.id to StoredModule.of(SafetyModule,next))
    return copy(groupModules=groupModules+(group to updated))
}
