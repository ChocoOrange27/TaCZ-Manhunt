// Rebuild the checked-in catalog from the official bundled pack. Node 20+ and JDK 21.
// The generated Java is pure metadata. Runtime item creation still uses the live TaCZ API.
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const root = path.resolve(__dirname, '..');
const archive = path.join(root, 'libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar');
const folder = 'assets/tacz/custom/tacz_default_gun';
function load(dir) {
    const file = name => path.join(dir, folder, name + '.json');
    const read = name => JSON.parse(fs.readFileSync(file(name), 'utf8').trim()
        .replace(/\/\*[\s\S]*?\*\/|\/\/[^\n\r]*/g, '').replace(/,\s*([}\]])/g, '$1'));
    const data = name => read('data/tacz/' + name);
    const list = group => fs.readdirSync(path.dirname(file('data/tacz/index/' + group + '/_')))
        .filter(f => f.endsWith('.json')).sort().map(f => f.slice(0, -5));
    const lang = ['zh_cn', 'en_us'].map(locale => read('assets/tacz/lang/' + locale));
    const names = key => lang.map(dict => dict[key].replace(/§./g, '').trim());
    const local = id => {
        if (!id.startsWith('tacz:')) throw Error('External resource ' + id);
        return id.slice(5);
    };
    const tags = tag => data('tacz_tags/attachments/' + tag)
        .flatMap(id => id.startsWith('#') ? tags(local(id.slice(1))) : [local(id)]);
    const guns = list('guns').map(key => {
        const index = data('index/guns/' + key);
        const gun = data('data/guns/' + local(index.data));
        const tag = 'allow_attachments/' + key;
        return { key, name: names(index.name)[1], slots: gun.allow_attachment_types || [],
            allow: new Set(fs.existsSync(file('data/tacz/tacz_tags/attachments/' + tag)) ? tags(tag) : []) };
    });
    const items = [];
    for (const key of list('attachments')) {
        const index = data('index/attachments/' + key);
        if (index.hidden || index.builtin_attachment) continue;
        const stats = data('data/attachments/' + local(index.data));
        const zoom = read('assets/tacz/display/attachments/' + local(index.display)).zoom;
        const fit = guns.filter(g => g.slots.includes(index.type) && g.allow.has(key)).map(g => g.key);
        if (!fit.length) throw Error('No compatible gun for ' + key);
        items.push({key, names: names(index.name), type: index.type, stats, zoom, fit});
    }
    return {items, guns};
}

function main() {
    const sha256 = require('node:crypto').createHash('sha256').update(fs.readFileSync(archive)).digest('hex');
    if (sha256 !== 'b7e1ce718ae38d62fa20d50708038265128350c1f9b363c21ca084613c8d6ce1')
        throw Error('Expected the official NeoForge 1.21.1 TaCZ 1.2.0-hotfix2 JAR');
    const temp = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'manhunt-index-'));
    try {
        execFileSync('jar', ['xf', archive, ...['data/tacz', 'assets/tacz/lang', 'assets/tacz/display/attachments']
            .map(name => folder + '/' + name)], {cwd: temp});
        generate(load(temp));
    } finally {
        fs.rmSync(temp, {recursive: true, force: true});
    }
}

// Prefixes in each menu keep the price list easy to audit. Prices are base CP.
const sections = [
    ['sight', '瞄具', 'sight_', {
        rmr_dot: 18, sro_dot: 18, okp7: 20, '1p87': 20, srs_02: 20, fastfire_pistol: 22, pk06_pistol: 22,
        deltapoint_pistol: 24, acro_pistol: 24, fastfire_rifle: 25, pk06_rifle: 25, deltapoint_rifle: 26,
        coyote: 26, t1: 28, '552': 30, exp3: 30, t2: 32, acro_rifle: 34, apm4s: 34, uh1: 45, infitac_fmp13: 160
    }],
    ['scope', '倍镜', 'scope_', {
        retro_2x: 38, '1866_4x': 40, '98k': 45, '1873_6x': 50, acog_ta31: 54, qmk152: 55, c79: 58,
        contender: 60, hamr: 65, elcan_4x: 68, mk4ert: 72, lpvo_1_6: 78, vudu: 82, standard_8x: 88,
        amg_10: 92, mk5hd: 115, xm157: 145, reap_ir: 225, xl50: 300
    }],
    ['muzzle', '枪口', 'muzzle_', {
        choke_sg: 30, brake_cthulhu: 32, brake_cyclone_d2: 35, compensator_trident: 38, brake_mastiff_sg: 40,
        brake_pioneer: 44, brake_trex: 48, brake_timeless50: 72
    }],
    ['silencer', '消音器', 'muzzle_silencer_', {
        ptilopsis: 42, mirage: 46, knight_qd: 50, phantom_s1: 54, ursus: 58, socom_rc1: 65, sg: 68, wraith: 90, vulture: 190
    }],
    ['magazine', '弹匣', '', {
        light_extended_mag_1: 30, light_extended_mag_2: 45, light_extended_mag_3: 65,
        extended_mag_1: 36, extended_mag_2: 56, extended_mag_3: 85,
        shotgun_extended_mag_1: 38, shotgun_extended_mag_2: 60, shotgun_extended_mag_3: 92,
        sniper_extended_mag_1: 45, sniper_extended_mag_2: 72, sniper_extended_mag_3: 110
    }],
    ['grip', '握把', 'grip_', {
        rk6: 16, se_5: 18, td: 19, rk0: 20, magpul_afg: 22, magpul_afg_2: 22, cobra: 25,
        vertical_talon: 26, vertical_military: 28, osovets_black: 32, troy: 35, rk1_b25u: 38, vertical_ranger: 42
    }],
    ['stock', '枪托', '', {
        oem_stock_removed: 14, stock_moe: 18, stock_m4ss: 20, stock_carbon_bone_c5: 22, stock_sba3: 24,
        stock_ripstock: 25, stock_ak12: 28, stock_tactical_ar: 32, stock_hk_slim_line: 34, stock_psg: 42,
        stock_heavy_ctr: 46, stock_militech_b5: 50
    }],
    ['laser', '激光', 'laser_', {nightstick: 24, compact: 30, ngal: 40, lopro: 52, peq6: 80}],
    ['ammo_mod', '弹药改装', 'ammo_mod_', {
        slug: 78, overpressure_recoil: 105, fmj: 125, i: 155, hp: 185, he: 420
    }],
    ['special', '特殊', '', {bayonet_6h3: 20, bayonet_m9: 24, deagle_golden_long_barrel: 65}]
];

const conversions = {
    slug: ['收束弹群，伤害 −25%', 'Tighter spread, damage −25%'],
    overpressure_recoil: ['伤害 +50%，击退翻倍，散布 +50%', 'Damage +50%, double knockback, spread +50%'],
    fmj: ['增强穿甲，伤害 −10%', 'More armor penetration, damage −10%'],
    i: ['点燃目标，伤害 +10%，穿甲 −20%', 'Ignites targets, damage +10%, penetration −20%'],
    hp: ['伤害 +30%，穿甲减半', 'Damage +30%, half armor penetration'],
    he: ['爆炸效果，射速 −15%，无爆头加成', 'Explosive, RPM −15%, no headshot bonus']
};

function tips({key, group, zoom, stats: s}) {
    if (group === 'ammo_mod') {
        const [zh, en] = conversions[key.slice(9)];
        return [zh + '。占用弹匣槽', en + '. Uses magazine slot'];
    }
    const parts = [];
    const add = (zh, en, amount) => parts.push([zh + amount, en + ' ' + amount]);
    const sign = n => n > 0 ? '+' + n : String(n);
    function change(value, zh, en) {
        if (value?.multiplier != null) add(zh, en, sign(Math.round((value.multiplier - 1) * 100)) + '%');
        else if (value?.addend != null) add(zh, en, sign(value.addend));
    }
    if (zoom?.length) add('倍率 ', 'Zoom', zoom.join('× / ') + '×');
    if (s.extended_mag_level) parts.push(['容量随枪型变化', 'Capacity varies by gun']);
    if (s.silence) add('枪声范围 ', 'Sound range', sign(s.silence.distance_addend));
    if (group === 'special' && s.melee) add('近战伤害 ', 'Melee damage', s.melee.damage);
    change(s.head_shot, '爆头倍率 ', 'Headshot');
    change(s.effective_range, '射程 ', 'Range');
    change(s.recoil?.pitch, '垂直后坐 ', 'Vertical recoil');
    change(s.recoil?.yaw, '水平后坐 ', 'Horizontal recoil');
    change(s.aim_inaccuracy, '开镜散布 ', 'ADS spread');
    change(s.inaccuracy, '腰射散布 ', 'Hip spread');
    change(s.sneak_inaccuracy, '潜行散布 ', 'Sneak spread');
    change(s.rpm, '射速 ', 'RPM');
    if (s.ads?.addend) add('开镜耗时 ', 'ADS time', sign(Math.round(s.ads.addend * 1000)) + ' ms');
    else change(s.ads, '开镜耗时 ', 'ADS time');
    if (!parts.length) throw Error('Missing description: ' + key);
    return [0, 1].map(lang => parts.map(p => p[lang]).join(' · '));
}

function generate({items, guns}) {
    const src = path.join(root, 'src/main/java/dev/manhunt');
    const market = fs.readFileSync(path.join(src, 'ArmsMarket.java'), 'utf8');
    const shop = [...market.matchAll(/new Gun\("([^"]+)", "[^"]+", "([^"]+)"/g)]
        .map(([, id, name]) => ({id, name}));
    if (!shop.length || shop.some(g => !guns.some(m => m.key === g.id))) throw Error('Check ArmsMarket gun IDs');
    const byId = new Map(items.map(i => [i.key, i]));
    const ordered = [];
    const groups = [];
    const fits = new Map();
    let pairs = 0;
    const q = JSON.stringify;
    const doc = [
        '# TaCZ Manhunt · 全配件价目表', '',
        '按 **B → 配件**，选左侧分类，翻页或滚动浏览。主手拿枪后点 **仅看适配**，也可关闭筛选替队友买。购买后关掉商店，持枪按 **Z** 打开 TaCZ 改装界面。已有同槽配件时，需要先更换。', '',
        '下表采用官方 1.2.0-hotfix2 默认枪包与 100% 商店倍率，列出店内枪型的直接适配关系。改过转接器或枪包时，以手中实物和 TaCZ 改装菜单为准。属性为单件的部分配置值，开镜耗时、散布、后坐越低越好。实际效果还受枪械和其他配件影响。', '',
        '**预算示例**　M4A1 配 T2 和军用握把共花 60 CP，加一包 5.56 弹药后合计 75 CP。若更看重隐蔽，可用 50 CP 买骑士快拆消音器，再花 30 CP 补两包弹药。', '',
        '| 分类 | 件数 | 基础价范围（CP） |', '|---|---:|---:|'
    ];
    const tables = [];
    for (const [group, title, prefix, costs] of sections) {
        groups.push(group);
        const prices = Object.values(costs);
        doc.push('| [' + title + '](#' + title + ') | ' + prices.length + ' | ' + Math.min(...prices) + '–' + Math.max(...prices) + ' |');
        tables.push('', '## ' + title, '');
        if (group === 'ammo_mod') tables.push('这些是安装在弹匣槽的改装件，与扩容弹匣互斥。枪仍消耗原口径弹药。高爆弹可能误伤自己和队友，效果受 TaCZ 服务端配置影响。', '');
        tables.push('| 配件 | CP | 主要效果 | 店内可装枪型 |', '|---|---:|---|---|');
        for (const [suffix, cost] of Object.entries(costs).sort((a, b) => a[1] - b[1])) {
            const key = prefix + suffix;
            const item = byId.get(key);
            if (!item || !Number.isInteger(cost) || cost <= 0 || key.length > 42) throw Error('Check SKU ' + key);
            byId.delete(key);
            const fit = item.fit.join(' ');
            if (!fits.has(fit)) fits.set(fit, 'FIT_' + fits.size);
            const labels = [...item.names];
            if (group === 'magazine') {
                const rank = ['I', 'II', 'III'][item.stats.extended_mag_level - 1];
                labels[0] = labels[0].replace('弹药扩容弹匣', '扩容弹匣') + ' ' + rank;
                labels[1] = labels[1].replace(/ Ammo Extended mag/i, ' mag') + ' ' + rank;
            }
            if (key === 'sight_t2') labels[0] = 'T2 红点';
            if (key === 'grip_vertical_military') labels[0] = '军用垂直握把';
            if (key === 'muzzle_choke_sg') labels[0] = '霰弹扼流器';
            if (key === 'scope_acog_ta31') labels[0] = 'TA31 瞄准镜';
            if (key === 'sight_fastfire_rifle') labels[0] = 'FastFire 增高反射式瞄具';
            const tip = tips({...item, group});
            const models = shop.filter(g => item.fit.includes(g.id)).map(g => g.name);
            if (!models.length) throw Error('No shop gun for ' + key);
            pairs += models.length;
            tables.push('| ' + labels[0] + ' | ' + cost + ' | ' + tip[0] + ' | ' + models.join('、') + ' |');
            ordered.push('            new Attachment(' + [key, group, ...labels, cost].map(x => q(x)).join(', ')
                + ', ' + fits.get(fit) + ',\n                    ' + q(tip[0]) + ', ' + q(tip[1]) + ')');
        }
    }
    if (byId.size) throw Error('Unpriced items: ' + [...byId.keys()].join(', '));
    doc.push('', '共 ' + items.length + ' 件，覆盖 ' + shop.length + ' 把店内枪械之间的 ' + pairs + ' 种直接搭配。隐藏件、内置虚拟部件与槽位转接选项不作为独立商品。', ...tables, '',
        '数据由 [目录工具](../tools/Index-Attachments.cjs) 从指定版本的官方枪包生成。', '');
    const java = [
        'package dev.manhunt;', '', 'import dev.manhunt.ArmsMarket.Attachment;',
        'import java.util.List;', 'import java.util.Map;', '',
        '// Generated by tools/Index-Attachments.cjs. Edit prices and groups there.',
        'final class AttachmentIndex {', '    private AttachmentIndex() {}', '',
        '    static final List<String> GROUPS = List.of(' + groups.map(g => q(g)).join(', ') + ');',
        '    static final Map<String, String> MODELS = Map.ofEntries(',
        guns.filter(m => !shop.some(g => g.id === m.key))
            .map(g => '            Map.entry(' + q(g.key) + ', ' + q(g.name) + ')').join(',\n') + ');', '',
        ...[...fits].map(([ids, key]) => '    private static final List<String> ' + key + ' = List.of(' + q(ids) + '.split(" "));'),
        '', '    static final List<Attachment> ITEMS = List.of(', ordered.join(',\n') + ');', '}', ''
    ];
    fs.writeFileSync(path.join(src, 'AttachmentIndex.java'), java.join('\n'));
    fs.writeFileSync(path.join(root, 'docs/ATTACHMENTS.md'), doc.join('\n'));
    console.log(items.length, 'attachments,', pairs, 'shop fits,', items.reduce((n, i) => n + i.fit.length, 0), 'total fits');
}

main();
