package dev.manhunt;

import java.util.List;

/**
 * Shared shop metadata for the default TaCZ 1.2.0-hotfix2 pack.
 * Keys are paths in the tacz namespace. Loaded counts include chambered rounds.
 * The server resolves actual items against its live pack in Arsenal.
 */
public final class ArmsMarket {
    private ArmsMarket() {}

    public record Gun(String key, String group, String name, String ammo, int loaded, int cost,
                      String zh, String en) {}

    public record Ammo(String key, String name, int count, int cost) {}

    public record Attachment(String key, String group, String zh, String en, int cost, List<String> guns,
                             String tipZh, String tipEn) {
        public Attachment {
            guns = List.copyOf(guns);
        }
    }

    public static final List<Gun> GUNS = List.of(
            new Gun("glock_17", "pistol", "Glock 17", "9mm", 17, 48,
                    "近身连点，留两发收尾", "Tap up close and save two shots"),
            new Gun("m1911", "pistol", "M1911", "45acp", 7, 48,
                    "七发短匣，靠掩体换弹", "Reload behind cover after seven shots"),
            new Gun("b93r", "pistol", "B93R", "9mm", 20, 66,
                    "三连发抢先手，远处切单发", "Open with triples and tap at range"),
            new Gun("deagle", "pistol", "Deagle", "50ae", 7, 78,
                    "高单发伤害，瞄稳再补枪", "Let the sights settle between hits"),
            new Gun("hk_mk23", "pistol", "MK23", "45acp", 12, 74,
                    "十二发大口径，近身精准补枪", "Finish close fights with twelve .45 rounds"),
            new Gun("deagle_golden", "pistol", "Golden Deagle", "357mag", 9, 96,
                    "九发金鹰，与犀牛共用弹药", "Nine shots, shares ammo with the Rhino"),
            new Gun("rhino357", "pistol", "Rhino .357", "357mag", 6, 102,
                    "六发左轮，抓对手探头的时机", "Time your six shots for enemy peeks"),
            new Gun("timeless50", "pistol", "Timeless .50", "50ae", 8, 125,
                    "八发重弹，开枪后等准星回落", "Let the sights settle after each heavy hit"),
            new Gun("tec_9", "pistol", "TEC-9", "9mm", 20, 136,
                    "全自动快射，贴身短点射", "Tap the trigger for close-range bursts"),

            new Gun("uzi", "smg", "UZI", "9mm", 20, 84,
                    "侧翼接近，短点射省弹", "Flank and fire short bursts up close"),
            new Gun("hk_mp5a5", "smg", "MP5A5", "9mm", 30, 95,
                    "贴近连射，过十八格会衰减", "Close to 18 blocks for full damage"),
            new Gun("ump45", "smg", "UMP45", "45acp", 25, 112,
                    "中近距离用两连发省弹", "Use pairs at midrange to save ammo"),
            new Gun("p90", "smg", "P90", "57x28", 50, 142,
                    "五十发穿甲弹，压住路口", "Hold a crossing with fifty AP rounds"),
            new Gun("hk_mp7a1", "smg", "MP7A1", "46x30", 20, 180,
                    "二十发穿甲弹，绕侧翼抓落单", "Flank isolated targets with twenty AP rounds"),
            new Gun("vector45", "smg", "Vector", "45acp", 20, 320,
                    "高射速短匣，切连发节省弹药", "Use burst mode to stretch the short magazine"),

            new Gun("m16a4", "rifle", "M16A4", "556x45", 30, 105,
                    "守住出口，三连发拦截", "Watch exits with three-round bursts"),
            new Gun("m4a1", "rifle", "M4A1", "556x45", 30, 115,
                    "近处连射，隔河切单发", "Spray up close and tap across rivers"),
            new Gun("ak47", "rifle", "AK-47", "762x39", 30, 115,
                    "单发较重，短点射控后坐", "Fire short bursts to control recoil"),
            new Gun("aug", "rifle", "AUG", "556x45", 30, 130,
                    "中距点射，边打边换掩体", "Tap at midrange and move between cover"),
            new Gun("m16a1", "rifle", "M16A1", "556x45", 20, 125,
                    "二十发短匣，拉开距离点射", "Pick off distant targets with single shots"),
            new Gun("ak74m", "rifle", "AK-74M", "545x39", 30, 145,
                    "中距控枪，备足专用小口径弹", "Carry spare 5.45 rounds for midrange fights"),
            new Gun("qbz_191", "rifle", "QBZ-191", "58x42", 30, 172,
                    "三十发通用步枪，沿林线追击", "Pursue along tree lines with thirty rounds"),
            new Gun("fn_fal", "rifle", "FN FAL", "308", 20, 250,
                    "中远距离稳射，近身切全自动", "Tap at range and switch to auto up close"),
            new Gun("hk416d", "rifle", "HK-416A5", "556x45", 30, 325,
                    "高射速抢点，压住对方换弹窗口", "Push with rapid fire while enemies reload"),
            new Gun("scar_h", "rifle", "SCAR-H", "308", 20, 445,
                    "重弹连点，守住开阔地过路口", "Watch open crossings with heavy follow-ups"),

            new Gun("m870", "heavy", "M870", "12g", 5, 90,
                    "守门伏击，拉泵时退回墙后", "Ambush at doors and pump behind cover"),
            new Gun("m1014", "heavy", "M1014", "12g", 6, 142,
                    "半自动霰弹，贴近再追击", "Close the gap for fast follow-ups"),
            new Gun("rpk", "heavy", "RPK", "762x39", 40, 160,
                    "四十发压制，掩护队友转移", "Cover a retreat with forty rounds"),
            new Gun("m249", "heavy", "M249", "556x45", 75, 180,
                    "七十五发分段压制，提早补弹", "Suppress in bursts and restock early"),
            new Gun("db_short", "heavy", "DB-2 Durin", "12g", 2, 82,
                    "双管贴身齐射，打完立刻回掩体", "Fire both barrels up close and retreat"),
            new Gun("spas_12", "heavy", "SPAS-12", "12g", 5, 305,
                    "五发霰弹，守楼梯和狭窄矿道", "Guard stairs and tight tunnels with five shells"),
            new Gun("aa12", "heavy", "AA12", "12g", 8, 560,
                    "近身切全自动，八发快速破点", "Switch to auto for an eight-shell push"),
            new Gun("pkm", "heavy", "PKM", "762x54", 75, 650,
                    "重机枪长点射，掩护全队渡河", "Cover river crossings with long bursts"),

            new Gun("sks_tactical", "marksman", "SKS Tactical", "762x39", 10, 125,
                    "半自动瞄头，与 AK 共用弹药", "Aim high and share ammo with the AK"),
            new Gun("m700", "marksman", "M700", "30_06", 5, 148,
                    "栓动伏击，拉栓时藏回掩体", "Duck into cover to cycle the bolt"),
            new Gun("mk14", "marksman", "MK14", "308", 10, 155,
                    "远处点射，近身切全自动", "Tap at range and switch to auto up close"),
            new Gun("svd", "marksman", "SVD", "762x54", 10, 168,
                    "远距守山脊，命中后连续补枪", "Watch ridges and follow up each hit"),
            new Gun("m1866", "marksman", "Winchester 1866", "45acp", 5, 105,
                    "杠杆步枪，与 M1911 共用弹药", "Lever action, shares ammo with the M1911"),
            new Gun("springfield1873", "marksman", "Springfield 1873", "45_70", 1, 152,
                    "单发伏击，击发后换位装弹", "One shot per reload, move after firing"),
            new Gun("kar98", "marksman", "Kar98k", "792x57", 4, 188,
                    "四发栓动，利用高地交替探头", "Cycle the bolt between peeks from high ground"),
            new Gun("scar_mk20", "marksman", "SCAR-MK20", "308", 10, 380,
                    "十发半自动，连续压制远处目标", "Chain hits at range with ten semi-auto shots"),
            new Gun("ai_awp", "marksman", "AWM", "338", 5, 1500,
                    "五发栓动，蹲守远处必经之路", "Hold long sightlines with five .338 rounds"),
            new Gun("m107", "marksman", "M107", "50bmg", 10, 1750,
                    "半自动重狙，远距快速补枪", "Land quick follow-ups with semi-auto .50 BMG"),
            new Gun("m95", "marksman", "M95", "50bmg", 5, 1850,
                    "五发大威力，开火后退回掩体", "Five heavy shots, cycle the bolt in cover"),
            new Gun("hm50b", "marksman", "HM50B", "50bmg", 10, 2000,
                    "十发栓动重狙，轮换狙击位", "Rotate firing positions with ten heavy shots")
    );

    public static final List<Ammo> AMMO = List.of(
            new Ammo("556x45", "5.56×45", 30, 15),
            new Ammo("9mm", "9 mm", 30, 12),
            new Ammo("762x39", "7.62×39", 30, 15),
            new Ammo("308", ".308", 20, 20),
            new Ammo("12g", "12 GA", 12, 14),
            new Ammo("45acp", ".45 ACP", 14, 8),
            new Ammo("50ae", ".50 AE", 14, 16),
            new Ammo("57x28", "5.7×28", 50, 24),
            new Ammo("30_06", ".30-06", 10, 16),
            new Ammo("762x54", "7.62×54", 20, 24),
            new Ammo("357mag", ".357 Mag", 18, 16),
            new Ammo("46x30", "4.6×30", 40, 18),
            new Ammo("545x39", "5.45×39", 30, 15),
            new Ammo("58x42", "5.8×42", 30, 15),
            new Ammo("792x57", "7.92×57", 12, 18),
            new Ammo("45_70", ".45-70", 8, 16),
            new Ammo("338", ".338 Lapua", 5, 95),
            new Ammo("50bmg", ".50 BMG", 5, 140)
    );

    public static final List<String> ATTACHMENT_GROUPS = AttachmentIndex.GROUPS;
    public static final List<Attachment> ATTACHMENTS = AttachmentIndex.ITEMS;

    public static String gunName(String id) {
        Gun gun = gun(id);
        return gun == null ? AttachmentIndex.MODELS.getOrDefault(id, id) : gun.name();
    }

    public static Gun gun(String key) {
        for (Gun gun : GUNS) if (gun.key().equals(key)) return gun;
        return null;
    }

    public static Ammo ammo(String key) {
        for (Ammo ammo : AMMO) if (ammo.key().equals(key)) return ammo;
        return null;
    }

    public static Attachment attachment(String key) {
        for (Attachment attachment : ATTACHMENTS) if (attachment.key().equals(key)) return attachment;
        return null;
    }
}
