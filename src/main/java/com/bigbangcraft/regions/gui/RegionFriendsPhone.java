package com.bigbangcraft.regions.gui;

import com.bigbangcraft.regions.BigBangRegions;
import com.bigbangcraft.regions.domain.RegionRole;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Lists shared regions while leaving membership and teleport checks on the server. */
final class RegionFriendsPhone {
    private static final Logger LOGGER = LoggerFactory.getLogger("bigbangregions-phone");
    private static final String MENUS = "com.pedrodalben.bigminecraftaddons.phone.PhoneMenus";
    private static final int PER_PAGE = 40;
    private RegionFriendsPhone() {}

    static boolean open(ServerPlayer player) { return open(player, 0); }

    private static boolean open(ServerPlayer player, int requestedPage) {
        if (!FabricLoader.getInstance().isModLoaded("bigminecraftaddons")) return false;
        final java.lang.reflect.Method method;
        try {
            method = Class.forName(MENUS).getMethod("openCards", ServerPlayer.class, String.class,
                    List.class, Map.class, BooleanSupplier.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
        var regions = RegionGuiHandler.findFriendRegions(player.getUUID());
        int last = Math.max(0, (regions.size() - 1) / PER_PAGE);
        int page = Math.clamp(requestedPage, 0, last);
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(regions.size(), start + PER_PAGE); index++) {
            var region = regions.get(index);
            var ownerId = region.getOwnerUuid();
            var owner = ownerId == null ? null : player.getServer().getPlayerList().getPlayer(ownerId);
            String ownerName = owner != null ? owner.getGameProfile().getName()
                    : ownerId == null ? "desconhecido" : ownerId.toString().substring(0, 8);
            String id = "region_" + (index - start);
            cards.add(Map.of("id", id, "label", region.getName(), "icon", "minecraft:compass",
                    "description", "Dono: " + ownerName + " • Cargo: "
                            + BigBangRegions.getRoleResolver().resolveRole(region, player.getUUID()).name()));
            String regionId = region.getId();
            actions.put(id, () -> teleport(player, regionId, page));
        }
        if (regions.isEmpty()) cards.add(Map.of("id", "empty", "label", "Nenhum terreno compartilhado",
                "icon", "minecraft:paper"));
        if (page > 0) add(cards, actions, "previous", "Anterior", () -> reopen(player, page - 1));
        if (page < last) add(cards, actions, "next", "Próximo", () -> reopen(player, page + 1));
        add(cards, actions, "invites", "Convites recebidos", () -> RegionGuiHandler.openInviteInboxMenu(player));
        try {
            return Boolean.TRUE.equals(method.invoke(null, player, "Terrenos de amigos", cards, actions,
                    (BooleanSupplier) () -> true));
        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
            LOGGER.error("Não foi possível abrir os terrenos de amigos no celular.", error);
            player.sendSystemMessage(Component.literal("Não foi possível abrir os terrenos de amigos."));
            return true;
        }
    }

    private static void teleport(ServerPlayer player, String regionId, int page) {
        var region = BigBangRegions.getRegionCache().get(regionId);
        if (region == null || !"ACTIVE".equals(region.getStatus())
                || BigBangRegions.getRoleResolver().resolveRole(region, player.getUUID()) == RegionRole.VISITOR) {
            player.sendSystemMessage(Component.literal("Você não tem mais acesso a esse terreno."));
            reopen(player, page);
            return;
        }
        try {
            Class.forName(MENUS).getMethod("dismiss", ServerPlayer.class).invoke(null, player);
            BigBangRegions.getAllocationCoordinator().teleportToRegionHome(player, region);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            player.sendSystemMessage(Component.literal("Não foi possível visitar esse terreno: " + error.getMessage()));
        }
    }

    private static void reopen(ServerPlayer player, int page) {
        if (!open(player, page)) RegionGuiHandler.openFriendsMenu(player);
    }

    private static void add(List<Map<String, String>> cards, Map<String, Runnable> actions,
                            String id, String label, Runnable action) {
        cards.add(Map.of("id", id, "label", label, "icon", "minecraft:paper"));
        actions.put(id, action);
    }
}
