package sodium.mymahjong.util

import sodium.mymahjong.scheduler.client.ClientScheduler
import sodium.mymahjong.scheduler.server.ServerScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment

/**
 * 用來在 [CoroutineScope] 之中,對 伺服器主線程 上使用 [delay]
 */
suspend fun delayOnServer(timeMills: Long) {
    var completed = false
    ServerScheduler.scheduleDelayAction(delay = timeMills) { completed = true }
    while (!completed) delay(10)
}

/**
 * 用來在 [CoroutineScope] 之中,對 客戶端主線程 上使用 [delay]
 */
@Environment(EnvType.CLIENT)
suspend fun delayOnClient(timeMills: Long) {
    var completed = false
    ClientScheduler.scheduleDelayAction(delay = timeMills) { completed = true }
    while (!completed) delay(10)
}