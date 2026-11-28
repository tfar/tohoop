package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId

fun device(name: String) = DeviceId(name)

fun user(name: String) = UserId(name)

fun hlc(
    wall: Long,
    counter: Int = 0,
    node: String = "dev_a",
) = Hlc(wall, counter, DeviceId(node))

fun listRef(id: String) = EntityRef(EntityType.LIST, id)

fun taskRef(id: String) = EntityRef(EntityType.TASK, id)

fun userRef(id: String) = EntityRef(EntityType.USER, id)
