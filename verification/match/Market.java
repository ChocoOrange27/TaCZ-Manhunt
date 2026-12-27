package dev.verification;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import dev.manhunt.ArmsMarket;
import dev.manhunt.Arsenal;
import dev.manhunt.View;
import dev.manhunt.View.Offer;
import dev.manhunt.Wire;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.manhunt.Setting.*;

/** Three rounds: real UI, gun and supply delivery, then every attachment and its direct fits. */
final class Market extends PanelScenario {
    private static final int LOCK = 11;
    private static final List<String> CONTROL = List.of("smoke", "flash", "slow");
    private volatile View client;
    private volatile boolean panel;
    private List<Offer> catalog;
    private final Set<String> purchased = new HashSet<>();
    private final Map<String, ItemStack> guns = new LinkedHashMap<>(), parts = new LinkedHashMap<>();
    private final Map<String, ItemStack> flasks = new LinkedHashMap<>();
    private int installed, shopInstalled, exclusive;
    private ThrownPotion projectile;
    private AreaEffectCloud cloud;

    Market(MinecraftServer server, SimulatedHunter bot) {
        super(server, bot);
        after(1, "A non-operator joins the other team", () -> command(hunter, "join hunter"));
        ui("Observe the real client's server snapshots", () -> {
            var previous = Wire.receiver;
            Wire.receiver = state -> {
                previous.accept(state);
                client = state;
                panel = mc.screen != null && mc.screen.getClass().getSimpleName().equals("FieldScreen");
            };
        });
        openPanel();
        click("runner");
        round(350, 450);
        browse();
        controls();
        stop();
        round(9900, 10000);
        after(2, "Schedule a locked attempt for every gun and inspect every order", this::orders);
    }

    private void openPanel() {
        // World loading and TaCZ resource setup may still be covering the game at the first client tick.
        until("B panel confirmed on render thread", () -> {
            if (panel) return true;
            if (server.getTickCount() % 10 == 0) mc.execute(() -> {
                if (mc.player != null && mc.getOverlay() == null && mc.screen == null) open();
            });
            return false;
        });
    }

    private void round(int opening, int cap) {
        ui("Configure M1911, " + LOCK + "s lock, no passive income, " + opening + " CP", () -> {
            var rules = new ArrayList<>(client.settings());
            rules.set(START.ordinal(), opening);
            rules.set(CAP.ordinal(), cap);
            rules.set(LEAD.ordinal(), 0);
            rules.set(LOADOUT.ordinal(), 2);
            rules.set(PISTOL_TIME.ordinal(), LOCK);
            rules.set(PASSIVE.ordinal(), 0);
            Wire.saveSettings(client.revision(), rules);
        });
        until("Server accepts test rules", () -> START.get(client.settings()) == opening);
        after(4, "Hunter ready", () -> command(hunter, "ready"));
        click("ready");
        click("start");
        until("Match starts", () -> phase("live") && client.phase().equals("live"));
        after(1, "Fresh balances, kits, income, cooldowns and pistol lock", () -> {
            for (var player : List.of(runner, hunter)) {
                var v = view(player);
                check(v.cp() == opening && v.mobs() == 0 && !v.decoy() && v.offers().stream()
                        .noneMatch(o -> o.category().equals("gun") || o.cooldown() > 0), "Leaked market state");
                check(Arsenal.heldGun(player.getMainHandItem()).equals("m1911"), "Missing M1911");
            }
            check(view(hunter).offers().stream().noneMatch(o -> o.key().equals("decoy")), "Hunter decoy");
        });
    }

    private void browse() {
        after(1, "Kill rewards 5 + 7 + 9 + 12 + 7 + 0 reach the default 40 CP cap", () -> {
            earn(runner, EntityType.ZOMBIE, 5);
            earn(runner, EntityType.SKELETON, 7);
            earn(runner, EntityType.CREEPER, 9);
            earn(runner, EntityType.BLAZE, 12);
            earn(runner, EntityType.BLAZE, 7);
            earn(runner, EntityType.ZOMBIE, 0);
            check(view(runner).cp() == 390 && view(runner).mobs() == 6, "Bounties");
        });
        after(1, "Tiny slime and magma cube pay zero, vindicator 16 and evoker 24", () -> {
            earn(hunter, EntityType.SLIME, 0);
            earn(hunter, EntityType.MAGMA_CUBE, 0);
            earn(hunter, EntityType.VINDICATOR, 16);
            earn(hunter, EntityType.EVOKER, 24);
        });
        openPanel();
        screenshot("45-market-ammo");
        ui("Starter ammo first, buy .45 ACP", () -> {
            check(ammoOrder().getFirst().equals("45acp"), "Starter ammo not first");
            press(label(offer(client, "45acp")));
        });
        after(7, "14 rounds cost 8 CP", () -> {
            int count = runner.getInventory().items.stream().filter(s -> s.getItem() instanceof IAmmo ammo
                    && ammo.getAmmoId(s).toString().equals("tacz:45acp")).mapToInt(ItemStack::getCount).sum();
            check(count == 74 && view(runner).cp() == 382, "Ammo delivery");
        });
        click("gun");
        screenshot("46-market-lock");
        until("Gun tab unlocks automatically", () -> client.chaseElapsed() == LOCK
                && client.offers().stream().anyMatch(o -> o.key().equals("m4a1")));
        after(1, "Inspect the server catalog received by the client", () -> {
            catalog = client.offers().stream().filter(o -> !o.category().equals("sell")).toList();
            check(catalog.stream().map(Offer::key).distinct().count() == catalog.size(), "Duplicate order keys");
            check(catalog.size() == 190 && catalog.stream().filter(o -> o.category().equals("gun")).count() == 45
                    && ammoOrder().size() == 18 && catalog.stream().filter(o -> o.category().equals("attachment")).count() == 108,
                    "Missing guns, ammo or attachments");
            check(offer(client, "ai_awp").price() == 1500, "Wrong AWM price");
            check(catalog.stream().allMatch(o -> o.price() > 0 && o.count() > 0 && !o.zh().isBlank()
                    && !o.en().isBlank() && !o.tipZh().isBlank() && !o.tipEn().isBlank()), "Missing shop metadata");
        });
        group("rifle", "47-market-rifle");
        ui("Buy an AK-47 from the rifle tab", () -> press(label(offer(client, "ak47"))));
        after(8, "115 CP charged, equip the purchased AK-47", () -> {
            check(view(runner).cp() == 267, "Rifle price");
            equip("ak47");
        });
        until("Held-gun 7.62x39 now first", () -> ammoOrder().getFirst().equals("762x39"));
        click("ammo");
        screenshot("48-market-priority");
        ui("Every ammunition quote across all pages", () -> verifyRows("ammo", ammoOffers()));
        click("gun");
        group("pistol", "49-market-pistol");
        group("smg", "50-market-smg");
        group("heavy", "51-market-heavy");
        group("marksman", "52-market-marksman");
        browseAttachments();
        click("gear");
        group("survival", "54-market-survival");
        click("sell");
        click("shop.bounties");
        screenshot("55-market-bounties");
        click("shop.resources");
        screenshot("56-market-resources");
        click("gear");
        group("tactical", "57-market-tactical");
        rejectOrders();
    }

    private void browseAttachments() {
        click("attachment");
        screenshot("53-market-attachment");
        ui("Page forward through the sights", () -> press(">"));
        screenshot("53b-market-page");
        ui("Return to the first page", () -> press("<"));
        for (String group : ArmsMarket.ATTACHMENT_GROUPS) {
            click("shop.group." + group);
            ui("Every " + group + " row exactly once, AK-47 matches first", () -> verifyPages(group, "ak47", false));
        }
        click("shop.group.magazine");
        click("shop.fitOnly");
        screenshot("53c-market-fit");
        ui("Only AK-47 compatible magazines remain; buy tier I", () -> {
            verifyPages("magazine", "ak47", true);
            press(label(offer(client, "extended_mag_1")));
        });
        after(7, "Server delivers the quoted magazine once and charges the quoted price", () -> {
            var o = offer(view(runner), "extended_mag_1");
            check(o.owned() == 1 && view(runner).cp() == 267 - o.price()
                    && stacks(runner).stream().anyMatch(s -> s.getItem() instanceof IAttachment a
                    && a.getAttachmentId(s).toString().equals("tacz:" + o.key())), "UI attachment order");
        });
        click("shop.group.grip");
        ui("No compatible grip on the AK-47", () -> verifyPages("grip", "ak47", true));
        screenshot("53d-market-empty");
        click("shop.fitOnly");
        ui("Turning the filter off restores grips", () -> verifyPages("grip", "ak47", false));
        click("shop.group.magazine");
        click("shop.fitOnly");
        after(1, "Swap back to the starter pistol with the shop open", () -> equip("m1911"));
        until("Server updates the priority caliber to .45 ACP", () -> ammoOrder().getFirst().equals("45acp"));
        ui("Filter follows the new gun", () -> verifyPages("magazine", "m1911", true));
        after(1, "Put away the pistol", () -> equip(""));
        ui("Empty hand disables the filter and restores all magazines", () -> {
            var filter = I18n.get("taczmanhunt.ui.shop.fitOnly");
            check(mc.screen.children().stream().anyMatch(w -> w instanceof Button b && !b.active
                    && b.getMessage().getString().equals(filter)), "Filter active without a gun");
            verifyPages("magazine", "", false);
        });
    }

    private void equip(String key) {
        var inv = runner.getInventory();
        var target = inv.items.stream().filter(s -> key.isEmpty() ? s.isEmpty() : Arsenal.heldGun(s).equals(key))
                .findFirst().orElseThrow();
        int slot = inv.items.indexOf(target);
        inv.setItem(slot, runner.getMainHandItem());
        inv.setItem(inv.selected, target);
        runner.inventoryMenu.broadcastChanges();
    }

    private void verifyPages(String group, String gun, boolean fitOnly) {
        check(Arsenal.heldGun(mc.player.getMainHandItem()).equals(gun), "Expected client gun " + gun);
        var offers = client.offers().stream().filter(o -> o.category().equals("attachment") && o.group().equals(group))
                .filter(o -> !fitOnly || ArmsMarket.attachment(o.key()).guns().contains(gun))
                .sorted(Comparator.comparing(o -> !ArmsMarket.attachment(o.key()).guns().contains(gun))).toList();
        verifyRows(group, offers);
    }

    private void verifyRows(String group, List<Offer> offers) {
        var expected = offers.stream().map(o -> label(o) + o.count() + "   -" + o.price() + " CP").toList();
        var rows = new ArrayList<String>();
        int page = 0;
        for (;; page++) {
            check(page <= expected.size(), "Pagination loop in " + group);
            var buttons = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
            buttons.stream().map(b -> b.getMessage().getString()).filter(t -> t.contains("  x")).forEach(rows::add);
            if (buttons.stream().noneMatch(b -> b.active && b.getMessage().getString().equals(">"))) break;
            press(">");
        }
        check(expected.equals(rows), "Rows for " + group + ": expected " + expected + ", got " + rows);
        while (page-- > 0) press("<");
    }

    private void rejectOrders() {
        for (String action : List.of("buy grip_cqr", "buy oem_barrel_cannon", "buy unknown_attachment",
                "sell extended_mag_1", "buy ai_awp")) {
            ui("Send invalid order " + action, () -> Wire.send(action));
            after(4, "No charge, reward or extra part for " + action, () -> {
                var state = view(runner);
                var o = offer(state, "extended_mag_1");
                check(o.owned() == 1 && offer(state, "ai_awp").owned() == 0 && state.cp() == 267 - o.price()
                        && stacks(runner).stream()
                        .filter(s -> s.getItem() instanceof IAttachment).mapToInt(ItemStack::getCount).sum() == 1,
                        "Invalid order changed balance or stock: " + action);
            });
        }
        after(3, "A full inventory rejects an attachment without spending CP", () -> {
            var inv = runner.getInventory();
            inv.clearContent();
            for (int i = 0; i < inv.items.size(); i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
            int cp = view(runner).cp();
            command(runner, "buy extended_mag_1");
            check(view(runner).cp() == cp && inv.items.stream().allMatch(s -> s.is(Items.STONE) && s.getCount() == 64),
                    "Full inventory changed");
        });
    }

    private void controls() {
        after(3, "Flash and smoke purchases have independent per-player clocks", () -> {
            buy(runner, "flash");
            buy(hunter, "smoke");
            for (var key : CONTROL) check(offer(view(runner), key).cooldown() == 12, "Cooldown on " + key);
        });
        after(4, "A second control order does not charge or deliver", () -> {
            check(ammoOrder().getFirst().equals("45acp"), "Non-gun main hand should prioritize starter ammunition");
            int cp = view(runner).cp();
            var held = runner.getMainHandItem().copy();
            command(runner, "buy slow");
            check(view(runner).cp() == cp && ItemStack.matches(held, runner.getMainHandItem())
                    && stacks(runner).size() == 1, "Cooldown bypass");
        });
        screenshot("58-market-cooldown");
        ui("Back to the world", () -> mc.screen.onClose());
    }

    private void orders() {
        after(2, "New round allows slowness immediately and pays the first zombie again", () -> {
            buy(runner, "slow");
            earn(runner, EntityType.ZOMBIE, 5);
            earn(runner, EntityType.SILVERFISH, 2);
        });
        for (var o : catalog) if (o.category().equals("gun")) {
            after(3, "Locked /mh buy " + o.key(), () -> {
                int cp = view(hunter).cp();
                int count = stacks(hunter).size();
                command(hunter, "buy " + o.key());
                check(view(hunter).chaseElapsed() < LOCK && view(hunter).cp() == cp && stacks(hunter).size() == count,
                        "Pistol lock bypass: " + o.key());
            });
        }
        until("Second round unlock", () -> view(runner).chaseElapsed() == LOCK);
        for (var o : catalog) if (!CONTROL.contains(o.key()) && !o.category().equals("attachment")) order(o);
        until("Shared control cooldown expires", () -> CONTROL.stream().allMatch(k -> offer(view(runner), k).cooldown() == 0));
        impacts();
        after(3, "Emergency .338 and .50 BMG are each capped at five rounds", () -> {
            rescue(runner, "ai_awp", "338");
            rescue(hunter, "m107", "50bmg");
        });
        stop();
        // The full catalog costs more than two maximum wallets. Reset balances without discounting prices.
        round(9800, 10000);
        for (var o : catalog) if (o.category().equals("attachment")) order(o);
        after(2, "Compare the complete shop against the installed TaCZ pack", this::pack);
        // Spread the installation checks across ticks, with a fresh copy for every pair.
        for (var a : ArmsMarket.ATTACHMENTS) {
            after(1, "Verify direct installation of " + a.key() + " on every official gun", () -> compatibility(a));
        }
        after(1, "Check all direct fits including non-shop guns", () -> {
            log("Installed " + installed + " pairs, " + shopInstalled + " on shop guns; "
                    + exclusive + " parts for other guns only");
            check(installed == 2758 && shopInstalled == 1816 && exclusive == 0, "Unexpected TaCZ fit counts");
        });
        stop();
    }

    private void rescue(ServerPlayer p, String key, String ammo) {
        var empty = guns.get(key).copy();
        var gun = (IGun) empty.getItem();
        gun.setCurrentAmmoCount(empty, 0);
        gun.setBulletInBarrel(empty, false);
        var inv = p.getInventory();
        inv.clearContent();
        inv.setItem(inv.selected, empty);
        int cp = view(p).cp();
        command(p, "rescue");
        check(view(p).cp() == cp && stacks(p).size() == 2 && offer(view(p), ammo).owned() == 5,
                "Emergency ammo for " + key);
    }

    private void order(Offer o) {
        after(3, "Purchase " + o.key() + " x" + o.count() + " for " + o.price() + " CP", () -> {
            var player = o.key().equals("decoy") || view(runner).cp() >= view(hunter).cp() ? runner : hunter;
            check(offer(view(player), o.key()).price() == o.price(), "Quote changed for " + o.key());
            buy(player, o.key());
        });
    }

    private void pack() {
        check(purchased.size() == catalog.size() && parts.size() == 108 && guns.size() == 45, "Incomplete orders");
        int excluded = 0;
        var available = new HashSet<String>();
        for (var entry : TimelessAPI.getAllCommonAttachmentIndex()) {
            var id = entry.getKey();
            if (!id.getNamespace().equals("tacz")) continue;
            var index = entry.getValue().getPojo();
            if (index.isHidden() || index.isBuiltinAttachment()) excluded++;
            else available.add(id.getPath());
        }
        check(excluded == 20 && parts.keySet().equals(available), "Missing visible or sold hidden part: " + excluded);
        for (var entry : TimelessAPI.getAllCommonGunIndex()) {
            var id = entry.getKey();
            if (!id.getNamespace().equals("tacz")) continue;
            var stack = guns.computeIfAbsent(id.getPath(), key -> Arsenal.gun(runner, key));
            check(!stack.isEmpty() && Arsenal.heldGun(stack).equals(id.getPath()), "Missing gun " + id);
        }
        check(guns.size() == 70, "Expected 70 default guns, got " + guns.size());
    }

    private void compatibility(ArmsMarket.Attachment a) {
        var part = parts.get(a.key());
        var attachment = (IAttachment)part.getItem();
        var type = attachment.getType(part);
        var expected = Set.copyOf(a.guns());
        var actual = new HashSet<String>();
        int shop = 0;
        for (var entry : guns.entrySet()) {
            var stack = entry.getValue().copy();
            var gun = (IGun)stack.getItem();
            if (!gun.allowAttachmentType(stack, type) || !gun.allowAttachment(stack, part)) continue;
            gun.installAttachment(runner.registryAccess(), stack, part.copy());
            check(attachment.getAttachmentId(part).equals(gun.getAttachmentId(stack, type)),
                    "TaCZ refused " + a.key() + " on " + entry.getKey());
            actual.add(entry.getKey());
            if (ArmsMarket.gun(entry.getKey()) != null) shop++;
        }
        check(!actual.isEmpty() && actual.equals(expected),
                "Fits for " + a.key() + ": expected " + expected + ", got " + actual);
        installed += actual.size();
        shopInstalled += shop;
        if (shop == 0) exclusive++;
    }

    private void impacts() {
        after(2, "Five purchased flasks available for controlled impacts", () -> {
            check(flasks.size() == 5, "Missing throwable flasks");
            hunter.getFoodData().setFoodLevel(4); // No vanilla or match regeneration during the healing check.
            hunter.setHealth(50);
        });
        splash("flash", MobEffects.BLINDNESS, 0, 60);
        splash("slow", MobEffects.MOVEMENT_SLOWDOWN, 1, 100);
        splash("speed", MobEffects.MOVEMENT_SPEED, 0, 300);
        after(1, "Throw the purchased healing flask", () -> throwFlask("heal"));
        after(2, "Direct healing II splash restores exactly 8 HP", () -> {
            log("Heal 50 -> " + hunter.getHealth());
            check(projectile.isRemoved() && hunter.getHealth() == 58, "Healing mismatch");
        });
        after(1, "Throw the purchased lingering flask onto ground next to hunter", () -> throwFlask("smoke"));
        after(4, "Lingering cloud waits before applying blindness", () -> {
            var nearby = hunter.serverLevel().getEntitiesOfClass(AreaEffectCloud.class, hunter.getBoundingBox().inflate(4));
            check(projectile.isRemoved() && nearby.size() == 1 && !hunter.hasEffect(MobEffects.BLINDNESS),
                    "Missing or premature cloud");
            cloud = nearby.getFirst();
            check(cloud.getOwner() == runner && cloud.getWaitTime() == 10, "Unexpected cloud owner or wait time");
        });
        after(10, "Lingering cloud blinds the hunter", () -> {
            verifyImpact("smoke", MobEffects.BLINDNESS, 0, 60);
            cloud.discard();
            hunter.removeAllEffects();
        });
    }

    private void splash(String key, Holder<MobEffect> effect, int amplifier, int ticks) {
        after(1, "Throw the purchased " + key + " flask", () -> throwFlask(key));
        after(2, key + " applies the advertised effect on impact", () -> verifyImpact(key, effect, amplifier, ticks));
    }

    private void throwFlask(String key) {
        hunter.removeAllEffects();
        boolean ground = key.equals("smoke");
        // Standard projectile collision. Launch just above the target or offset onto the adjacent ground.
        projectile = new ThrownPotion(runner.serverLevel(), runner);
        projectile.setItem(flasks.get(key).copy());
        projectile.setPos(hunter.position().add(ground ? 1 : 0, ground ? 1 : 2.4, 0));
        projectile.setDeltaMovement(0, -0.75, 0);
        check(runner.serverLevel().addFreshEntity(projectile), "Failed to launch " + key);
    }

    private void verifyImpact(String key, Holder<MobEffect> effect, int amplifier, int ticks) {
        var applied = hunter.getEffect(effect);
        check(projectile.isRemoved() && applied != null && applied.getAmplifier() == amplifier, "Impact " + key);
        log(key + " amplifier=" + applied.getAmplifier() + " remaining ticks=" + applied.getDuration());
        check(applied.getDuration() >= ticks - 4 && applied.getDuration() <= ticks, "Effect duration " + key);
        check(!runner.hasEffect(effect), "Distant thrower unexpectedly affected by " + key);
    }

    private void buy(ServerPlayer p, String key) {
        var before = view(p);
        var o = offer(before, key);
        // Isolate the complete delivered stack even for items already present in the starter kit.
        p.getInventory().clearContent();
        command(p, "buy " + key);
        var result = view(p);
        check(result.cp() == before.cp() - o.price(), "Order failed " + key + " " + result.message());
        check(purchased.add(key), "Repeated purchase " + key);
        var items = stacks(p);
        if (key.equals("decoy")) {
            check(result.decoy() && items.isEmpty(), "Decoy not deployed");
            return;
        }
        check(items.size() == 1 && items.getFirst().getCount() == o.count(), "Incorrect delivery: " + key + " " + items);
        check(offer(result, key).owned() == o.count(), "Incorrect server-side inventory count " + key);
        var stack = items.getFirst();
        var id = "tacz:" + key;
        if (o.category().equals("gun")) {
            var gun = (IGun)stack.getItem();
            check(gun.getGunId(stack).toString().equals(id), "Gun ID " + key);
            var data = TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).orElseThrow().getGunData();
            var chamber = gun.hasBulletInBarrel(stack);
            int loaded = gun.getCurrentAmmoCount(stack) + (chamber ? 1 : 0);
            check(loaded == ArmsMarket.gun(key).loaded() && ArmsMarket.gun(key).ammo().equals(data.getAmmoId().getPath()),
                    "Tooltip does not match TaCZ " + key);
            check(chamber == (data.getBolt() != Bolt.OPEN_BOLT) && loaded == data.getAmmoAmount() && loaded > 0
                    && gun.getFireMode(stack) == data.getFireModeSet().getFirst(), "Gun state " + key);
            check(TimelessAPI.getCommonAmmoIndex(data.getAmmoId()).isPresent()
                    && offer(result, data.getAmmoId().getPath()).category().equals("ammo"), "Unavailable caliber " + key);
            guns.put(key, stack.copy());
            log(key + " loaded=" + loaded + " caliber=" + data.getAmmoId());
        } else if (o.category().equals("ammo")) {
            var ammo = ((IAmmo)stack.getItem()).getAmmoId(stack);
            check(ammo.toString().equals(id) && TimelessAPI.getCommonAmmoIndex(ammo).isPresent(), "Ammo ID " + key);
        } else if (o.category().equals("attachment")) {
            var part = ((IAttachment)stack.getItem()).getAttachmentId(stack);
            check(part.toString().equals(id) && TimelessAPI.getCommonAttachmentIndex(part).isPresent(), "Part ID " + key);
            parts.put(key, stack.copy());
        } else {
            verifySupplies(stack, key);
            if (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) flasks.put(key, stack.copy());
        }
    }

    private static void verifySupplies(ItemStack stack, String key) {
        var effect = switch (key) {
            case "flash", "smoke" -> MobEffects.BLINDNESS;
            case "slow" -> MobEffects.MOVEMENT_SLOWDOWN;
            case "heal" -> MobEffects.HEAL;
            case "speed" -> MobEffects.MOVEMENT_SPEED;
            case "vision" -> MobEffects.NIGHT_VISION;
            case "fireproof" -> MobEffects.FIRE_RESISTANCE;
            default -> null;
        };
        if (effect != null) {
            var item = switch (key) {
                case "smoke" -> Items.LINGERING_POTION;
                case "vision", "fireproof" -> Items.POTION;
                default -> Items.SPLASH_POTION;
            };
            check(stack.is(item), "Wrong potion type for " + key);
            var contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null) for (var e : contents.getAllEffects()) if (e.is(effect)) return;
            throw new AssertionError("Missing potion effect for " + key);
        }
        var expected = switch (key) {
            case "medical" -> Items.GOLDEN_APPLE;
            case "bread" -> Items.BREAD;
            case "steak" -> Items.COOKED_BEEF;
            case "water" -> Items.WATER_BUCKET;
            case "pearl" -> Items.ENDER_PEARL;
            case "blocks" -> Items.COBBLESTONE;
            case "torches" -> Items.TORCH;
            case "shield" -> Items.SHIELD;
            case "web" -> Items.COBWEB;
            case "boat" -> Items.OAK_BOAT;
            case "ladder" -> Items.LADDER;
            default -> throw new AssertionError("Unrecognized supply " + key);
        };
        check(stack.is(expected), "Wrong item for " + key);
    }

    private void earn(ServerPlayer killer, EntityType<? extends Mob> type, int payout) {
        var mob = type.create(killer.serverLevel());
        var before = view(killer);
        check(mob != null, "Cannot create " + type);
        if (mob instanceof Slime slime) slime.setSize(1, true);
        mob.setNoAi(true);
        mob.setPos(killer.position().add(9, 0, 0));
        check(killer.serverLevel().addFreshEntity(mob), "Spawn " + type);
        mob.hurt(killer.damageSources().playerAttack(killer), 500);
        var state = view(killer);
        check(state.mobs() == before.mobs() + 1 && state.cp() == before.cp() + payout, "Bounty " + type);
        log(type + " gained=" + payout + " balance=" + state.cp());
    }

    private void group(String group, String file) {
        click("shop.group." + group);
        ui("Inspect " + group + " and capture " + file, () -> {
            var visible = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .map(b -> b.getMessage().getString()).filter(t -> t.contains("  x")).toList();
            var allowed = client.offers().stream().filter(o -> o.group().equals(group)).map(this::label).toList();
            check(!visible.isEmpty() && visible.stream().allMatch(row -> allowed.stream().anyMatch(row::startsWith)),
                    "Wrong category " + group + " " + visible);
            capture(file);
            if (ArmsMarket.GUNS.stream().anyMatch(g -> g.group().equals(group)))
                verifyRows(group, client.offers().stream().filter(o -> o.group().equals(group)).toList());
        });
    }

    private String label(Offer o) {
        return (mc.getLanguageManager().getSelected().startsWith("zh") ? o.zh() : o.en()) + "  x";
    }

    private List<String> ammoOrder() {
        return ammoOffers().stream().map(Offer::key).toList();
    }

    private List<Offer> ammoOffers() {
        return client.offers().stream().filter(o -> o.category().equals("ammo")).toList();
    }

    private static Offer offer(View v, String key) {
        return v.offers().stream().filter(o -> o.key().equals(key)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing offer " + key));
    }

    private static List<ItemStack> stacks(ServerPlayer player) {
        return player.getInventory().items.stream().filter(s -> !s.isEmpty()).toList();
    }

    private void stop() {
        after(4, "Administrative stop", () -> command(runner, "stop"));
        until("Client receives settlement", () -> client.phase().equals("end"));
        after(4, "Lobby inventory and health restored", () -> {
            for (var p : List.of(runner, hunter))
                check(p.getInventory().isEmpty() && p.getMaxHealth() == 20, "Leaked stock");
        });
    }
}
