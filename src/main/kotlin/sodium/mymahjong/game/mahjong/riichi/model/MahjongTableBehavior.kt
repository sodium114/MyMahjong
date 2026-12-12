package sodium.mymahjong.game.mahjong.riichi.model

import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener

/**
 * 麻將桌行為, 發送數據包 [MahjongTablePayloadListener] 用
 * */
enum class MahjongTableBehavior {
    //c2s
    JOIN,
    LEAVE,
    READY,
    NOT_READY,
    START, // s2c: 入座失败时返回原因
    KICK,
    ADD_BOT,
    CHANGE_RULE,
    CHANGE_MODE,

    /** 儲存四川麻將規則設定（extraData 是規則 JSON） */
    CHANGE_SICHUAN_RULE,

    /** 玩家在模式選擇頁按下「進入房間」，請伺服端開等待室 GUI */
    ENTER_ROOM,

    //s2c
    OPEN_TABLE_WAITING_GUI,
    OPEN_TABLE_PLAYING_GUI,

    /** 開啟第一級頁面（只有「加入遊戲」） */
    OPEN_JOIN_GUI,

    //both
    OPEN_RULES_EDITOR_GUI,

    /** 開啟四川麻將規則設定頁 */
    OPEN_SICHUAN_RULE_EDITOR_GUI,

    SOLO_TEST,
}
