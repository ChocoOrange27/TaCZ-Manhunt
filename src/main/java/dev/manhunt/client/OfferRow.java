package dev.manhunt.client;

import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import static dev.manhunt.client.FieldKit.*;

/** A server quote. Keep the price and quantity visible even when the name needs truncating. */
final class OfferRow extends FieldKit.Control {
    enum Fit {
        EMPTY("empty", DIM), LOCKED("locked", GOLD), YES("yes", TEAL), NO("no", RED);

        final String key;
        final int color;

        Fit(String key, int color) {
            this.key = "shop.fit." + key;
            this.color = color;
        }
    }

    private final String key, name, quantity, cost, caption, helpText;
    private String status;
    private final int statusColor;
    private final ItemStack icon;
    private final String stock;

    OfferRow(Font font, int x, int y, int width, int height, View view, View.Offer item, boolean zh, boolean available) {
        this(font, x, y, width, height, view, item, zh, available, ItemStack.EMPTY, null,
                () -> Wire.send((item.category().equals("sell") ? "sell " : "buy ") + item.key()));
    }

    OfferRow(Font font, int x, int y, int width, int height, View view, View.Offer item, boolean zh, boolean available,
             ItemStack icon, Fit fit, Runnable click) {
        super(font, x, y, width, height, "", item.category().equals("sell") ? GOLD : TEAL, false, click);
        this.icon = icon;
        stock = fit != null && item.owned() > 0 ? "x" + item.owned() : "";
        boolean sell = item.category().equals("sell");
        boolean decoy = item.key().equals("decoy");
        boolean armed = decoy && view.decoy();
        int deficit = item.price() - view.cp();
        key = item.key();
        name = zh ? item.zh() : item.en();
        quantity = "  x" + (sell ? item.owned() : item.count());
        cost = (sell ? "+" + (long) item.owned() * item.price() : "-" + item.price()) + " CP";
        setMessage(Component.literal(name + quantity + "   " + cost));
        active = available && (sell ? item.owned() > 0 : deficit <= 0 && item.cooldown() == 0 && !armed);

        String owned = tr(switch (item.category()) {
            case "ammo" -> "shop.loose";
            case "attachment" -> "shop.uninstalled";
            default -> "shop.owned";
        }, item.owned());
        if (fit != null) status = tr(fit.key);
        else if (sell) status = tr("shop.unit", item.price());
        else if (armed) status = tr("decoy.armed");
        else if (deficit > 0) status = tr("short", deficit);
        else status = decoy ? tr("shop.deploy") : owned;
        statusColor = fit != null ? fit.color : !available || sell ? MUTED : !active ? GOLD : decoy ? TEAL : MUTED;

        String detail = zh ? item.tipZh() : item.tipEn();
        caption = height >= 24 && item.category().equals("gun")
                ? detail.lines().skip(1).findFirst().orElse("") : "";
        if (decoy) detail += "\n" + tr("shop.decoy.cooldown", Setting.DECOY_REST.get(view.settings()));
        String help = name + quantity + "    " + cost;
        if (fit != null) help += "\n" + status + "   /   " + owned;
        if (!detail.isBlank()) help += "\n" + detail;
        if (fit == null && !sell && !decoy) help += "\n" + owned;
        if (!available) help += "\n" + tr("locked");
        else if (sell) help += "\n" + (active ? tr("unit", item.price()) : tr("shop.noStock"));
        else if (active) help += "\n" + tr(decoy ? "shop.deploy" : "purchase") + "  ·  " + tr("shop.after", -deficit);
        else {
            if (armed) help += "\n" + tr("decoy.armed");
            if (deficit > 0) help += "\n" + tr("short", deficit);
        }
        helpText = help;
        if (item.cooldown() > 0) updateCooldown(item);
        else setTooltip(Tooltip.create(Component.literal(helpText)));
    }

    void updateCooldown(View.Offer item) {
        if (!key.equals(item.key())) return;
        status = tr("shop.cooldown", item.cooldown());
        setTooltip(Tooltip.create(Component.literal(helpText + "\n" + status)));
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
        boolean hover = isHoveredOrFocused();
        g.fill(getX(), getY(), getRight(), getBottom(), hover ? LINE : TILE);
        g.fill(getX(), getY(), getX() + 2, getBottom(), active ? accent : DIM);
        boolean attachment = !icon.isEmpty();
        int tx = getX() + Math.max(attachment ? 48 : 60, font.width(cost) + 12);
        int middle = getY() + (height - 8) / 2;
        int ty = middle - (caption.isEmpty() ? 0 : 5);
        g.drawString(font, cost, tx - font.width(cost) - 6, middle, active ? accent : MUTED, false);
        g.fill(tx, getY() + 3, tx + 1, getBottom() - 3, hover ? MUTED : LINE);
        int right = getRight() - 7 - font.width(status);
        g.drawString(font, status, right, ty, statusColor, false);
        if (attachment) {
            g.renderItem(icon, tx + 4, middle - 4);
            if (!stock.isEmpty()) {
                right -= font.width(stock) + 6;
                g.drawString(font, stock, right, ty, GOLD, false);
            }
            g.drawString(font, fit(font, name, right - tx - 29), tx + 23, ty, active ? WHITE : MUTED, false);
            return;
        }
        String title = fit(font, name, right - tx - 15 - font.width(quantity)) + quantity;
        g.drawString(font, title, tx + 7, ty, active ? WHITE : MUTED, false);
        if (!caption.isEmpty()) g.drawString(font, fit(font, caption, getRight() - tx - 14), tx + 7, ty + 11, MUTED, false);
    }
}
