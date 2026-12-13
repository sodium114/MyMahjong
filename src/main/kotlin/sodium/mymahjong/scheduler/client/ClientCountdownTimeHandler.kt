package sodium.mymahjong.scheduler.client

import net.minecraft.client.MinecraftClient
import net.minecraft.client.world.ClientWorld

/** Riichi timers are driven by the server, including the transition to extra time. */
object ClientCountdownTimeHandler {
    private var world: ClientWorld? = null
    private var time: String? = null

    val remaining: String?
        get() = time?.takeIf { world != null && world === MinecraftClient.getInstance().world }

    fun update(base: Int?, extra: Int?) {
        if (base == null || extra == null) {
            world = null
            time = null
            if (OptionalBehaviorHandler.waiting) OptionalBehaviorHandler.cancel()
            return
        }
        world = MinecraftClient.getInstance().world
        time = when {
            base > 0 && extra > 0 -> "剩余 $base + $extra 秒"
            base > 0 -> "剩余 $base 秒"
            extra > 0 -> "加时剩余 $extra 秒"
            else -> null
        }
    }
}
