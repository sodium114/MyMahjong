"""等待室：把按钮的送出动作包成 request()，开画面瞬间那一波激活键不当作玩家操作。
之前守卫之所以失效，是因为另一个改动会不断重开画面、反复重置计时，守卫等于常开；
那个重开循环已经删掉了，所以按界面各自计时是安全的。"""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
p = root / 'src/main/kotlin/sodium/mymahjong/client/gui/screen/MahjongTableWaitingScreen.kt'
s = p.read_text(encoding='utf-8')

# 1. 加入 openedAt + request() 到 MahjongTableGui
anchor = '    //控件相關\n'
helper = '''    /** 畫面建立的時間，用來擋掉「開啟瞬間那一波激活」 */
    private val openedAt: Long = System.currentTimeMillis()

    /**
     * 送出操作請求。
     *
     * 畫面剛開起來的前 [GUARD_MS] 毫秒內忽略：LibGui 的按鈕除了滑鼠點擊，
     * 鍵盤的 Enter／小鍵盤 Enter／空格也算激活鍵（`WWidget.isActivationKey`：257、335、32），
     * 畫面開啟瞬間會把當時畫面上**所有**按鈕一起引爆——實測日誌裡一次右鍵就讓四顆按鈕
     * 在同一毫秒全部送出請求。那一下不是玩家操作，必須丟掉，否則模式會被亂切、
     * 機器人會被亂加。
     *
     * 這裡按「這個畫面」的建立時間計時（不是全域），所以只要不反覆重開畫面，
     * 就不會把玩家後續的正常點擊一起吃掉。
     * */
    private fun request(behavior: MahjongTableBehavior, extraData: String = "") {
        if (System.currentTimeMillis() - openedAt < GUARD_MS) return
        sendPayloadToServer(
            payload = MahjongTablePayload(
                behavior = behavior,
                pos = mahjongTable.pos,
                extraData = extraData
            )
        )
    }

'''
s = s.replace(anchor, helper + anchor, 1)

# 2. 把所有 sendPayloadToServer(...MahjongTablePayload...) 換成 request(...)
pattern = re.compile(
    r'sendPayloadToServer\(\s*payload = MahjongTablePayload\(\s*behavior = (MahjongTableBehavior\.\w+),\s*'
    r'pos = mahjongTable\.pos(?:\s*,\s*extraData = ([^\n)]+?))?\s*\)\s*\)',
    re.S)
def repl(m):
    beh, extra = m.group(1), m.group(2)
    return 'request(%s, %s)' % (beh, extra.strip() if extra else '""')
s, n = pattern.subn(repl, s)

# 3. GUARD_MS 常數
s = s.replace('        private const val BUTTON_PADDING = 5',
              '        private const val BUTTON_PADDING = 5\n\n        /** 開畫面後忽略按鈕觸發的時間，單位毫秒 */\n        private const val GUARD_MS = 600L')

p.write_text(s, encoding='utf-8')
print('  包裝了 %d 處送出動作' % n)