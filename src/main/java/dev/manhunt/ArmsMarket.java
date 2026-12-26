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

    public record Attachment(String key, String zh, String en, int cost, List<String> guns) {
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

            new Gun("uzi", "smg", "UZI", "9mm", 20, 84,
                    "侧翼接近，短点射省弹", "Flank and fire short bursts up close"),
            new Gun("hk_mp5a5", "smg", "MP5A5", "9mm", 30, 95,
                    "贴近连射，过十八格会衰减", "Close to 18 blocks for full damage"),
            new Gun("ump45", "smg", "UMP45", "45acp", 25, 112,
                    "中近距离用两连发省弹", "Use pairs at midrange to save ammo"),
            new Gun("p90", "smg", "P90", "57x28", 50, 142,
                    "五十发穿甲弹，压住路口", "Hold a crossing with fifty AP rounds"),

            new Gun("m16a4", "rifle", "M16A4", "556x45", 30, 105,
                    "守住出口，三连发拦截", "Watch exits with three-round bursts"),
            new Gun("m4a1", "rifle", "M4A1", "556x45", 30, 115,
                    "近处连射，隔河切单发", "Spray up close and tap across rivers"),
            new Gun("ak47", "rifle", "AK-47", "762x39", 30, 115,
                    "单发较重，短点射控后坐", "Fire short bursts to control recoil"),
            new Gun("aug", "rifle", "AUG", "556x45", 30, 130,
                    "中距点射，边打边换掩体", "Tap at midrange and move between cover"),

            new Gun("m870", "heavy", "M870", "12g", 5, 90,
                    "守门伏击，拉泵时退回墙后", "Ambush at doors and pump behind cover"),
            new Gun("m1014", "heavy", "M1014", "12g", 6, 142,
                    "半自动霰弹，贴近再追击", "Close the gap for fast follow-ups"),
            new Gun("rpk", "heavy", "RPK", "762x39", 40, 160,
                    "四十发压制，掩护队友转移", "Cover a retreat with forty rounds"),
            new Gun("m249", "heavy", "M249", "556x45", 75, 180,
                    "七十五发分段压制，提早补弹", "Suppress in bursts and restock early"),

            new Gun("sks_tactical", "marksman", "SKS Tactical", "762x39", 10, 125,
                    "半自动瞄头，与 AK 共用弹药", "Aim high and share ammo with the AK"),
            new Gun("m700", "marksman", "M700", "30_06", 5, 148,
                    "栓动伏击，拉栓时藏回掩体", "Duck into cover to cycle the bolt"),
            new Gun("mk14", "marksman", "MK14", "308", 10, 155,
                    "远处点射，近身切全自动", "Tap at range and switch to auto up close"),
            new Gun("svd", "marksman", "SVD", "762x54", 10, 168,
                    "远距守山脊，命中后连续补枪", "Watch ridges and follow up each hit")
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
            new Ammo("762x54", "7.62×54", 20, 24)
    );

    // In this pack the TA31 and Knight QD have the same list of compatible shop guns.
    private static final List<String> TA31_AND_KNIGHT = List.of(
            "uzi", "hk_mp5a5", "ump45", "p90", "m16a4", "m4a1", "ak47", "aug",
            "rpk", "m249", "sks_tactical", "m700", "mk14", "svd");

    public static final List<Attachment> ATTACHMENTS = List.of(
            new Attachment("sight_t2", "T2 红点", "T2 red dot", 32,
                    List.of("deagle", "uzi", "hk_mp5a5", "ump45", "p90", "m16a4", "m4a1",
                            "ak47", "aug", "m1014", "rpk", "m249", "sks_tactical", "m700", "mk14", "svd")),
            new Attachment("grip_vertical_military", "军用垂直握把", "Vertical grip", 28,
                    List.of("hk_mp5a5", "ump45", "m16a4", "m4a1", "m249", "sks_tactical", "mk14")),
            new Attachment("light_extended_mag_1", "轻型扩容弹匣 I", "Light mag I", 30,
                    List.of("glock_17", "m1911", "b93r", "deagle", "uzi", "hk_mp5a5", "ump45")),
            new Attachment("scope_acog_ta31", "TA31 瞄准镜", "TA31 ACOG", 54, TA31_AND_KNIGHT),
            new Attachment("muzzle_silencer_knight_qd", "骑士快拆消音器", "Knight QD silencer", 50, TA31_AND_KNIGHT),
            new Attachment("muzzle_choke_sg", "霰弹扼流器", "Shotgun choke", 30,
                    List.of("m870", "m1014"))
    );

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
