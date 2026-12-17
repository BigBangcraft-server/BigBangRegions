package com.bigbangcraft.regions.gui;

import com.bigbangcraft.regions.BigBangRegions;
import com.bigbangcraft.regions.domain.Region;
import com.bigbangcraft.regions.domain.RegionRole;
import com.bigbangcraft.regions.flag.RegionFlagRegistry;
import com.bigbangcraft.regions.flag.RegionFlagDefinition;
import com.bigbangcraft.regions.flag.RegionFlagValueType;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import org.slf4j.LoggerFactory;

/** Optional phone navigation; actual flag updates use the existing region menu. */
final class RegionFlagPhone {
    private static final String MENUS = "com.pedrodalben.bigminecraftaddons.phone.PhoneMenus";
    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
    private static final Set<String> VISITOR = Set.of("visitor-build", "visitor-usage", "visitor-item-frames", "visitor-armor-stands");
    private RegionFlagPhone() {}

    static boolean categories(ServerPlayer player, Region region) {
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        var categories = RegionFlagRegistry.getCategories();
        for (int i = 0; i < Math.min(8, categories.size()); i++) {
            String category = categories.get(i), id = "category_" + i;
            cards.add(card(id, category, "Abrir configurações desta categoria", "minecraft:knowledge_book"));
            actions.put(id, () -> RegionGuiHandler.openFlagsCategoryMenu(player, region, category));
        }
        cards.add(card("back", "Voltar", "", "minecraft:arrow"));
        actions.put("back", () -> RegionGuiHandler.openMainMenu(player, region));
        return open(player, "Flags do terreno", cards, actions, available(player, region));
    }

    static boolean category(ServerPlayer player, Region region, String category) {
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        var flags = RegionFlagRegistry.getByCategory(category);
        for (int i = 0; i < Math.min(flags.size(), SLOTS.length); i++) {
            var flag = flags.get(i);
            String flagId = flag.getId(), id = "flag_" + i, shown = region.getFlagValue(flagId);
            boolean editable = flag.getValueType() == RegionFlagValueType.BOOLEAN && canEdit(player, region, flag);
            String description = flag.getDescription() + (VISITOR.contains(flagId)
                    ? " • Afeta visitantes; alteração pede confirmação." : "");
            if (flag.getValueType() != RegionFlagValueType.BOOLEAN) description += " • Edição visual indisponível para este tipo.";
            if (!canEdit(player, region, flag)) description += " • Você não pode alterar esta flag.";
            cards.add(card(id, flagId + " [" + shown + "]", description,
                    editable ? "minecraft:lever" : "minecraft:paper"));
            if (editable) {
                int slot = SLOTS[i];
                actions.put(id, () -> {
                    if (VISITOR.contains(flagId)) confirm(player, region, category, flagId, shown, slot);
                    else change(player, region, category, flagId, shown, slot, false);
                });
            }
        }
        cards.add(card("back", "Voltar", "", "minecraft:arrow"));
        actions.put("back", () -> RegionGuiHandler.openFlagsMenu(player, region));
        return open(player, category, cards, actions, available(player, region));
    }

    private static void confirm(ServerPlayer player, Region region, String category, String flag,
                                String shown, int slot) {
        String next = "ALLOW".equalsIgnoreCase(shown) ? "DENY" : "ALLOW";
        var cards = List.of(card("state", flag, "Alterar de " + shown + " para " + next + ". Afeta visitantes.", "minecraft:lever"),
                card("confirm", "Confirmar alteração", "", "minecraft:lime_dye"),
                card("cancel", "Cancelar", "", "minecraft:arrow"));
        var actions = Map.<String, Runnable>of("confirm", () -> change(player, region, category, flag, shown, slot, true),
                "cancel", () -> RegionGuiHandler.openFlagsCategoryMenu(player, region, category));
        if (!open(player, "Confirmar flag", cards, actions, available(player, region))) {
            RegionGuiHandler.openFlagsCategoryMenu(player, region, category);
        }
    }

    private static void change(ServerPlayer player, Region region, String category, String flag,
                               String shown, int slot, boolean visitor) {
        if (!available(player, region).getAsBoolean()) return;
        var currentFlags = RegionFlagRegistry.getByCategory(category);
        int position = -1;
        for (int i = 0; i < SLOTS.length; i++) if (SLOTS[i] == slot) { position = i; break; }
        if (position < 0 || position >= currentFlags.size() || !flag.equals(currentFlags.get(position).getId())) {
            RegionGuiHandler.openFlagsCategoryMenu(player, region, category);
            return;
        }
        if (!canEdit(player, region, currentFlags.get(position))) {
            player.sendSystemMessage(Component.literal("Você não tem permissão para alterar esta flag."));
            RegionGuiHandler.openFlagsCategoryMenu(player, region, category);
            return;
        }
        if (!Objects.equals(shown, region.getFlagValue(flag))) {
            player.sendSystemMessage(Component.literal("A flag mudou. Confira o valor atual antes de alterar."));
            RegionGuiHandler.openFlagsCategoryMenu(player, region, category);
            return;
        }
        var menu = new RegionFlagCategoryMenu(0, player.getInventory(), player, region, category);
        menu.clicked(slot, 0, visitor ? ClickType.QUICK_MOVE : ClickType.PICKUP, player);
    }

    private static BooleanSupplier available(ServerPlayer player, Region region) {
        return () -> {
            var current = BigBangRegions.getRegionCache().get(region.getId());
            return current == region && "ACTIVE".equals(current.getStatus())
                    && (player.getUUID().equals(current.getOwnerUuid())
                    || BigBangRegions.getRoleResolver().resolveRole(current, player.getUUID()) != RegionRole.VISITOR);
        };
    }

    private static boolean canEdit(ServerPlayer player, Region region, RegionFlagDefinition flag) {
        RegionRole role = player.getUUID().equals(region.getOwnerUuid()) ? RegionRole.OWNER
                : BigBangRegions.getRoleResolver().resolveRole(region, player.getUUID());
        return canRoleEdit(role, flag.getEditableBy());
    }

    static boolean canRoleEdit(RegionRole role, String editableBy) {
        return role != null && java.util.Arrays.stream(editableBy.split(","))
                .map(String::trim).anyMatch(role.name()::equalsIgnoreCase);
    }

    private static Map<String, String> card(String id, String label, String description, String icon) {
        return Map.of("id", id, "label", label, "description", description, "icon", icon);
    }

    private static boolean open(ServerPlayer player, String title, List<Map<String, String>> cards,
                                Map<String, Runnable> actions, BooleanSupplier available) {
        if (!FabricLoader.getInstance().isModLoaded("bigminecraftaddons")) return false;
        final java.lang.reflect.Method method;
        try {
            method = Class.forName(MENUS).getMethod("openCards", ServerPlayer.class, String.class,
                    List.class, Map.class, BooleanSupplier.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(null, player, title, cards, actions, available));
        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
            LoggerFactory.getLogger("bigbangregions-phone").error("Não foi possível abrir as flags no celular.", error);
            player.sendSystemMessage(Component.literal("Não foi possível abrir as flags no celular."));
            return true;
        }
    }
}
