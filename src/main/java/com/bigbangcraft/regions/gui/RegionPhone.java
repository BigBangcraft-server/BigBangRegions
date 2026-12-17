package com.bigbangcraft.regions.gui;

import com.bigbangcraft.regions.BigBangRegions;
import com.bigbangcraft.regions.domain.Region;
import com.bigbangcraft.regions.domain.RegionRole;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Optional presentation of the existing region navigation; actions remain in RegionMainMenu. */
final class RegionPhone {
    private static final Logger LOGGER = LoggerFactory.getLogger("bigbangregions-phone");
    private static final String MENUS = "com.pedrodalben.bigminecraftaddons.phone.PhoneMenus";
    private static final Set<Integer> ACTIONS = Set.of(11, 13, 15, 17, 19, 20, 21, 22, 24, 26);
    private RegionPhone() {}

    static boolean open(ServerPlayer player, Region region) {
        if (!FabricLoader.getInstance().isModLoaded("bigminecraftaddons")) return false;
        final java.lang.reflect.Method open;
        final java.lang.reflect.Method nativeReturn;
        try {
            var api = Class.forName(MENUS);
            open = api.getMethod("openCards", ServerPlayer.class, String.class,
                    java.util.List.class, Map.class, BooleanSupplier.class);
            nativeReturn = nativeReturn(api);
        } catch (ReflectiveOperationException | LinkageError error) {
            return false;
        }
        BooleanSupplier available = () -> {
            Region current = BigBangRegions.getRegionCache().get(region.getId());
            return current == region && "ACTIVE".equals(current.getStatus())
                    && (player.getUUID().equals(current.getOwnerUuid())
                    || BigBangRegions.getRoleResolver().resolveRole(current, player.getUUID()) != RegionRole.VISITOR);
        };
        var menu = new RegionMainMenu(0, player.getInventory(), player, region);
        var items = menu.phoneItems();
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        for (int slot = 0; slot < items.getContainerSize(); slot++) {
            var stack = items.getItem(slot);
            if (stack.isEmpty() || stack.getHoverName().getString().isBlank()) continue;
            var lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream()
                    .map(Component::getString).map(RegionPhone::plain).filter(line -> !line.isBlank()).toList();
            String id = "slot_" + slot;
            cards.add(Map.of("id", id, "label", plain(stack.getHoverName().getString()),
                    "description", String.join(" • ", lore),
                    "icon", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
            if (ACTIONS.contains(slot)) {
                int selected = slot;
                actions.put(id, () -> {
                    if (selected == 11 || selected == 22) {
                        close(player);
                        menu.phoneClick(selected);
                    } else if (nativeReturn == null) {
                        menu.phoneClick(selected);
                    } else {
                        try {
                            nativeReturn.invoke(null, player, (Runnable) () -> menu.phoneClick(selected),
                                    (Runnable) () -> RegionGuiHandler.openMainMenu(player, region), available);
                        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
                            LOGGER.error("Não foi possível abrir o painel do terreno.", error);
                            player.sendSystemMessage(Component.literal("Não foi possível abrir o painel do terreno."));
                        }
                    }
                });
            }
        }
        try {
            return Boolean.TRUE.equals(open.invoke(null, player, "Seu terreno", cards, actions, available));
        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
            LOGGER.error("Não foi possível abrir o terreno no celular.", error);
            player.sendSystemMessage(Component.literal("Não foi possível abrir o terreno no celular."));
            return true;
        }
    }

    // Only read the display rows. The player's inventory never enters the phone payload.
    static boolean panel(ServerPlayer player, Region region, String title,
                         java.util.function.Supplier<net.minecraft.world.inventory.ChestMenu> factory) {
        var api = RegionInvitePhone.openMethod();
        if (api == null) return false;
        var menu = factory.get();
        boolean admin = menu instanceof RegionAdminMenu;
        boolean expansion = menu instanceof RegionExpansionMenu;
        long price = expansion ? pricePerBlock() : 0;
        BooleanSupplier valid = () -> {
            if (region == null) return true; // Allocation is checked by createRequest on selection.
            if (BigBangRegions.getRegionCache().get(region.getId()) != region) return false;
            if (admin) return BigBangRegions.getPermissionManager().hasPermission(player, "bigbangregions.admin.panel");
            return "ACTIVE".equals(region.getStatus()) && player.getUUID().equals(region.getOwnerUuid())
                    && (!expansion || price == pricePerBlock());
        };
        if (!valid.getAsBoolean()) {
            player.sendSystemMessage(Component.literal("Painel indisponível. Abra o terreno novamente."));
            return true;
        }
        var cards = new ArrayList<Map<String,String>>();
        var actions = new LinkedHashMap<String,Runnable>();
        for (int index = 0; index < menu.getRowCount() * 9; index++) {
            int slot = index;
            var item = menu.getSlot(slot).getItem();
            String name = plain(item.getHoverName().getString()).strip();
            if (item.isEmpty() || name.isEmpty()) continue;
            String id = "slot_" + slot;
            String detail = item.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream()
                    .map(Component::getString).map(RegionPhone::plain).filter(line -> !line.isBlank())
                    .collect(java.util.stream.Collectors.joining(" • "));
            if (menu instanceof RegionChunkLoaderMenu && slot < 45) {
                for (var line : detail.split(" • ")) {
                    if (line.startsWith("Chunk Pos: ")) name = line.substring(11) + " " + (item.is(net.minecraft.world.item.Items.LIME_WOOL)
                            ? "• Selecionado" : "• Inativo");
                }
            }
            boolean biome = menu instanceof BiomeSelectionMenu;
            boolean delete = menu instanceof RegionDeleteConfirmMenu;
            boolean info = (delete && slot == 13) || (biome && slot == 4)
                    || (expansion && slot == 22 && item.is(net.minecraft.world.item.Items.BOOK))
                    || (menu instanceof RegionChunkLoaderMenu && (slot == 49 || slot == 52));
            if (expansion && item.is(net.minecraft.world.item.Items.EMERALD)) {
                cards.add(Map.of("id","quote","label","Resumo da expansão","description",detail));
            }
            cards.add(Map.of("id",id,"label",name,"description",detail,
                    "icon",BuiltInRegistries.ITEM.getKey(item.getItem()).toString()));
            if (info) continue;
            actions.put(id, () -> {
                if (!valid.getAsBoolean()) return;
                boolean paging = biome && (slot == 48 || slot == 50);
                if (biome && !paging && (RegionGuiHandler.findOwnedRegion(player.getUUID()) != null
                        || BigBangRegions.getAllocationCoordinator().getActiveRequest(player.getUUID()) != null)) {
                    close(player);
                    RegionGuiHandler.openMenu(player);
                    return;
                }
                if ((biome && !paging) || (delete && slot == 15) || (admin && (slot == 10 || slot == 11))
                        || (expansion && item.is(net.minecraft.world.item.Items.EMERALD))) close(player);
                menu.clicked(slot, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
                if (paging) panel(player, null, title, () -> menu);
            });
        }
        return RegionInvitePhone.open(api, player, title, cards, actions, valid);
    }

    private static long pricePerBlock() {
        return BigBangRegions.getConfigManager().getConfig().getRegionExpansion().getPricePerAddedBlock();
    }

    private static java.lang.reflect.Method nativeReturn(Class<?> api) {
        try {
            return api.getMethod("openNativeWithReturn", ServerPlayer.class, Runnable.class, Runnable.class,
                    BooleanSupplier.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    private static String plain(String text) {
        return text.replaceAll("(?i)§[0-9a-fk-or]", "");
    }

    private static void close(ServerPlayer player) {
        try {
            Class.forName(MENUS).getMethod("dismiss", ServerPlayer.class).invoke(null, player);
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.debug("Não foi possível fechar o celular do terreno.", error);
        }
    }
}
