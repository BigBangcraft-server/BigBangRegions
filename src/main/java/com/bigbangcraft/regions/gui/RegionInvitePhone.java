package com.bigbangcraft.regions.gui;

import com.bigbangcraft.regions.BigBangRegions;
import com.bigbangcraft.regions.domain.Region;
import com.bigbangcraft.regions.domain.RegionRole;
import com.bigbangcraft.regions.invite.RegionInvite;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Optional invitation pages. Ownership, expiry and status remain authoritative in the service. */
final class RegionInvitePhone {
    private static final Logger LOGGER = LoggerFactory.getLogger("bigbangregions-phone");
    private static final String MENUS = "com.pedrodalben.bigminecraftaddons.phone.PhoneMenus";
    private static final int PER_PAGE = 40;

    private RegionInvitePhone() {}

    static boolean inbox(ServerPlayer player) { return inbox(player, 0); }

    static boolean manage(ServerPlayer player, Region region) { return manage(player, region.getId(), 0); }

    private static boolean manage(ServerPlayer player, String regionId, int requestedPage) {
        Method open = openMethod();
        if (open == null) return false;
        if (!hasAccess(player, regionId)) {
            player.sendSystemMessage(Component.literal("Você não tem mais acesso a esse terreno."));
            close(player);
            return true;
        }
        var region = BigBangRegions.getRegionCache().get(regionId);
        var targets = player.getServer().getPlayerList().getPlayers().stream()
                .filter(target -> !target.getUUID().equals(player.getUUID()))
                .filter(target -> BigBangRegions.getRoleResolver().resolveRole(region, target.getUUID()) == RegionRole.VISITOR)
                .sorted(java.util.Comparator.comparing(target -> target.getGameProfile().getName())).toList();
        int last = Math.max(0, (targets.size() - 1) / PER_PAGE);
        int page = Math.clamp(requestedPage, 0, last);
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(targets.size(), start + PER_PAGE); index++) {
            var target = targets.get(index);
            String id = "player_" + (index - start);
            cards.add(Map.of("id", id, "label", target.getGameProfile().getName(), "icon", "minecraft:player_head",
                    "description", "Convidar como membro"));
            UUID targetId = target.getUUID();
            actions.put(id, () -> send(player, regionId, targetId, page));
        }
        if (targets.isEmpty()) cards.add(Map.of("id", "empty", "label", "Nenhum jogador disponível", "icon", "minecraft:paper"));
        if (page > 0) add(cards, actions, "previous", "Anterior", () -> manageOrNative(player, regionId, page - 1));
        if (page < last) add(cards, actions, "next", "Próximo", () -> manageOrNative(player, regionId, page + 1));
        add(cards, actions, "received", "Convites recebidos", () -> RegionGuiHandler.openInviteInboxMenu(player));
        add(cards, actions, "sent", "Convites enviados", () -> sentOrNative(player, regionId, 0));
        add(cards, actions, "back", "Voltar", () -> {
            var current = BigBangRegions.getRegionCache().get(regionId);
            if (current == null || !hasAccess(player, regionId)) close(player);
            else RegionGuiHandler.openMainMenu(player, current);
        });
        return open(open, player, "Convites", cards, actions, () -> hasAccess(player, regionId));
    }

    private static void send(ServerPlayer player, String regionId, UUID targetId, int page) {
        var target = player.getServer().getPlayerList().getPlayer(targetId);
        var region = BigBangRegions.getRegionCache().get(regionId);
        if (target == null || region == null) {
            player.sendSystemMessage(Component.literal("Jogador ou terreno indisponível."));
        } else {
            try {
                RegionInvite invite = BigBangRegions.getInviteService().sendInvite(
                        region, player.getUUID(), targetId, RegionRole.MEMBER, 86_400_000L);
                player.sendSystemMessage(Component.literal("Convite enviado para " + target.getGameProfile().getName() + "."));
                RegionGuiHandler.sendInviteNotification(target, invite);
            } catch (RuntimeException error) {
                player.sendSystemMessage(Component.literal("Convite indisponível: " + error.getMessage()));
            }
        }
        manageOrNative(player, regionId, page);
    }

    static boolean sent(ServerPlayer player, Region region) { return sent(player, region.getId(), 0); }

    private static boolean sent(ServerPlayer player, String regionId, int requestedPage) {
        Method open = openMethod();
        if (open == null) return false;
        if (!hasAccess(player, regionId)) {
            player.sendSystemMessage(Component.literal("Você não tem mais acesso a esse terreno."));
            close(player);
            return true;
        }
        var invites = BigBangRegions.getInviteService().getPendingInvitesSentBy(player.getUUID(), regionId);
        int last = Math.max(0, (invites.size() - 1) / PER_PAGE);
        int page = Math.clamp(requestedPage, 0, last);
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(invites.size(), start + PER_PAGE); index++) {
            var invite = invites.get(index);
            String id = "invite_" + (index - start);
            var invited = player.getServer().getPlayerList().getPlayer(invite.getInvitedUuid());
            String name = invited == null ? invite.getInvitedUuid().toString().substring(0, 8)
                    : invited.getGameProfile().getName();
            cards.add(Map.of("id", id, "label", name, "icon", "minecraft:paper",
                    "description", "Cargo oferecido: " + RegionMembersPhone.roleName(invite.getRole())));
            String inviteId = invite.getId();
            actions.put(id, () -> confirmCancel(player, regionId, inviteId, name, page));
        }
        if (invites.isEmpty()) cards.add(Map.of("id", "empty", "label", "Nenhum convite enviado", "icon", "minecraft:paper"));
        if (page > 0) add(cards, actions, "previous", "Anterior", () -> sentOrNative(player, regionId, page - 1));
        if (page < last) add(cards, actions, "next", "Próximo", () -> sentOrNative(player, regionId, page + 1));
        add(cards, actions, "back", "Voltar", () -> manageOrNative(player, regionId, 0));
        return open(open, player, "Convites enviados", cards, actions, () -> hasAccess(player, regionId));
    }

    private static void confirmCancel(ServerPlayer player, String regionId, String id, String name, int page) {
        boolean pending = BigBangRegions.getInviteService().getPendingInvitesSentBy(player.getUUID(), regionId)
                .stream().anyMatch(invite -> invite.getId().equals(id));
        Method open = openMethod();
        if (!pending || open == null) { sentOrNative(player, regionId, page); return; }
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        cards.add(Map.of("id", "info", "label", "Cancelar convite de " + name + "?", "icon", "minecraft:paper"));
        add(cards, actions, "cancel", "Cancelar convite", () -> {
            try {
                BigBangRegions.getInviteService().cancelInvite(id, player.getUUID());
                player.sendSystemMessage(Component.literal("Convite cancelado."));
            } catch (RuntimeException error) {
                player.sendSystemMessage(Component.literal("Convite indisponível: " + error.getMessage()));
            }
            sentOrNative(player, regionId, page);
        });
        add(cards, actions, "back", "Voltar", () -> sentOrNative(player, regionId, page));
        if (!open(open, player, "Confirmar cancelamento", cards, actions, () -> hasAccess(player, regionId))) {
            sentOrNative(player, regionId, page);
        }
    }

    static boolean hasAccess(ServerPlayer player, String regionId) {
        Region current = BigBangRegions.getRegionCache().get(regionId);
        return current != null && "ACTIVE".equals(current.getStatus())
                && (player.getUUID().equals(current.getOwnerUuid())
                || BigBangRegions.getRoleResolver().resolveRole(current, player.getUUID()) != RegionRole.VISITOR);
    }

    private static void manageOrNative(ServerPlayer player, String regionId, int page) {
        if (manage(player, regionId, page)) return;
        Region region = BigBangRegions.getRegionCache().get(regionId);
        if (region != null && hasAccess(player, regionId)) RegionGuiHandler.openInvitesMenu(player, region);
        else close(player);
    }

    private static void sentOrNative(ServerPlayer player, String regionId, int page) {
        if (sent(player, regionId, page)) return;
        Region region = BigBangRegions.getRegionCache().get(regionId);
        if (region != null && hasAccess(player, regionId)) RegionGuiHandler.openSentInvitesMenu(player, region);
        else close(player);
    }

    private static boolean inbox(ServerPlayer player, int requestedPage) {
        Method open = openMethod();
        if (open == null) return false;
        var invites = BigBangRegions.getInviteService().getPendingInvitesForPlayer(player.getUUID());
        int last = Math.max(0, (invites.size() - 1) / PER_PAGE);
        int page = Math.clamp(requestedPage, 0, last);
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(invites.size(), start + PER_PAGE); index++) {
            var invite = invites.get(index);
            String id = "invite_" + (index - start);
            var region = BigBangRegions.getRegionCache().get(invite.getRegionId());
            String name = region == null ? invite.getRegionId() : region.getName();
            var inviter = player.getServer().getPlayerList().getPlayer(invite.getInvitedByUuid());
            String by = inviter == null ? invite.getInvitedByUuid().toString().substring(0, 8)
                    : inviter.getGameProfile().getName();
            cards.add(Map.of("id", id, "label", name, "icon", "minecraft:paper",
                    "description", "Convidado por " + by + " • Cargo: " + RegionMembersPhone.roleName(invite.getRole())));
            String inviteId = invite.getId();
            actions.put(id, () -> detailsOrInbox(player, inviteId, page));
        }
        if (invites.isEmpty()) cards.add(Map.of("id", "empty", "label", "Nenhum convite pendente", "icon", "minecraft:paper"));
        if (page > 0) add(cards, actions, "previous", "Anterior", () -> inboxOrNative(player, page - 1));
        if (page < last) add(cards, actions, "next", "Próximo", () -> inboxOrNative(player, page + 1));
        add(cards, actions, "back", "Voltar", () -> {
            var region = RegionGuiHandler.findPlayerRegion(player.getUUID());
            if (region == null) close(player);
            else RegionGuiHandler.openMainMenu(player, region);
        });
        return open(open, player, "Convites recebidos", cards, actions);
    }

    private static void detailsOrInbox(ServerPlayer player, String id, int page) {
        RegionInvite invite = BigBangRegions.getInviteService().getPendingInvitesForPlayer(player.getUUID())
                .stream().filter(value -> value.getId().equals(id)).findFirst().orElse(null);
        if (invite == null || invite.isExpired(System.currentTimeMillis())) {
            player.sendSystemMessage(Component.literal("Esse convite não está mais disponível."));
            inboxOrNative(player, page);
            return;
        }
        Method open = openMethod();
        if (open == null) { inboxOrNative(player, page); return; }
        var region = BigBangRegions.getRegionCache().get(invite.getRegionId());
        String name = region == null ? invite.getRegionId() : region.getName();
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        cards.add(Map.of("id", "info", "label", name, "icon", "minecraft:paper",
                "description", "Cargo: " + RegionMembersPhone.roleName(invite.getRole()) + " • Aceitar concede acesso ao terreno."));
        add(cards, actions, "accept", "Aceitar convite", () -> respond(player, id, true, page));
        add(cards, actions, "decline", "Recusar convite", () -> respond(player, id, false, page));
        add(cards, actions, "back", "Voltar", () -> inboxOrNative(player, page));
        if (!open(open, player, "Confirmar convite", cards, actions)) inboxOrNative(player, page);
    }

    private static void respond(ServerPlayer player, String id, boolean accept, int page) {
        try {
            if (accept) BigBangRegions.getInviteService().acceptInvite(id, player.getUUID());
            else BigBangRegions.getInviteService().declineInvite(id, player.getUUID());
            player.sendSystemMessage(Component.literal(accept ? "Convite aceito." : "Convite recusado."));
            RegionGuiHandler.openMenu(player);
        } catch (RuntimeException error) {
            player.sendSystemMessage(Component.literal("Convite indisponível: " + error.getMessage()));
            inboxOrNative(player, page);
        }
    }

    private static void inboxOrNative(ServerPlayer player, int page) {
        if (!inbox(player, page)) RegionGuiHandler.openInviteInboxMenu(player);
    }

    static void add(List<Map<String, String>> cards, Map<String, Runnable> actions,
                            String id, String label, Runnable action) {
        cards.add(Map.of("id", id, "label", label, "icon", "minecraft:arrow"));
        actions.put(id, action);
    }

    static Method openMethod() {
        if (!FabricLoader.getInstance().isModLoaded("bigminecraftaddons")) return null;
        try {
            return Class.forName(MENUS).getMethod("openCards", ServerPlayer.class, String.class,
                    List.class, Map.class, BooleanSupplier.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    private static boolean open(Method method, ServerPlayer player, String title,
                                List<Map<String, String>> cards, Map<String, Runnable> actions) {
        return open(method, player, title, cards, actions, () -> true);
    }

    static boolean open(Method method, ServerPlayer player, String title,
                                List<Map<String, String>> cards, Map<String, Runnable> actions,
                                BooleanSupplier available) {
        try {
            return Boolean.TRUE.equals(method.invoke(null, player, title, cards, actions, available));
        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
            LOGGER.error("Não foi possível abrir os convites no celular.", error);
            player.sendSystemMessage(Component.literal("Não foi possível abrir os convites no celular."));
            return true;
        }
    }

    static void close(ServerPlayer player) {
        try {
            Class.forName(MENUS).getMethod("dismiss", ServerPlayer.class).invoke(null, player);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // A native menu can still be closed if the optional API is unavailable.
        } finally {
            player.closeContainer();
        }
    }
}
