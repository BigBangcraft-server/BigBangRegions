package com.bigbangcraft.regions.gui;

import com.bigbangcraft.regions.BigBangRegions;
import com.bigbangcraft.regions.domain.Region;
import com.bigbangcraft.regions.domain.RegionRole;
import com.bigbangcraft.regions.invite.RegionInvite;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Phone navigation for member roles; the membership service owns every mutation. */
final class RegionMembersPhone {
    private static final int PER_PAGE = 40;
    private enum Operation { PROMOTE, DEMOTE, REMOVE, TRANSFER }
    private RegionMembersPhone() {}

    static boolean open(ServerPlayer player, Region region) { return open(player, region.getId(), 0); }

    private static boolean open(ServerPlayer player, String regionId, int requestedPage) {
        var api = RegionInvitePhone.openMethod();
        if (api == null) return false;
        if (!RegionInvitePhone.hasAccess(player, regionId)) {
            player.sendSystemMessage(Component.literal("Você não tem mais acesso a esse terreno."));
            RegionInvitePhone.close(player);
            return true;
        }
        Region region = BigBangRegions.getRegionCache().get(regionId);
        var members = region.getMembers().values().stream()
                .sorted(Comparator.<com.bigbangcraft.regions.domain.RegionMember>comparingInt(member -> member.getRole().getLevel())
                        .reversed().thenComparing(member -> member.getUuid().toString())).toList();
        int last = Math.max(0, (members.size() - 1) / PER_PAGE);
        int page = Math.clamp(requestedPage, 0, last);
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(members.size(), start + PER_PAGE); index++) {
            var member = members.get(index);
            UUID target = member.getUuid();
            var online = player.getServer().getPlayerList().getPlayer(target);
            String name = online == null ? target.toString() : online.getGameProfile().getName();
            String id = "member_" + (index - start);
            cards.add(Map.of("id", id, "label", name, "icon", "minecraft:player_head",
                    "description", "Cargo: " + roleName(member.getRole()) + (online == null ? " • Offline" : " • Online")));
            actions.put(id, () -> details(player, regionId, target, page));
        }
        if (members.isEmpty()) cards.add(Map.of("id", "empty", "label", "Nenhum membro cadastrado", "icon", "minecraft:paper"));
        if (page > 0) RegionInvitePhone.add(cards, actions, "previous", "Anterior", () -> reopen(player, regionId, page - 1));
        if (page < last) RegionInvitePhone.add(cards, actions, "next", "Próximo", () -> reopen(player, regionId, page + 1));
        RegionInvitePhone.add(cards, actions, "invites", "Convites", () -> {
            var current = BigBangRegions.getRegionCache().get(regionId);
            if (current != null) RegionGuiHandler.openInvitesMenu(player, current);
        });
        RegionInvitePhone.add(cards, actions, "back", "Voltar", () -> {
            var current = BigBangRegions.getRegionCache().get(regionId);
            if (current != null) RegionGuiHandler.openMainMenu(player, current);
        });
        return RegionInvitePhone.open(api, player, "Membros", cards, actions,
                () -> RegionInvitePhone.hasAccess(player, regionId));
    }

    private static void details(ServerPlayer player, String regionId, UUID target, int page) {
        var api = RegionInvitePhone.openMethod();
        Region region = BigBangRegions.getRegionCache().get(regionId);
        if (api == null || region == null || !RegionInvitePhone.hasAccess(player, regionId)) {
            reopen(player, regionId, page);
            return;
        }
        RegionRole role = BigBangRegions.getRoleResolver().resolveRole(region, target);
        if (role == RegionRole.VISITOR || role == RegionRole.OWNER) {
            player.sendSystemMessage(Component.literal("Esse membro não está mais disponível."));
            reopen(player, regionId, page);
            return;
        }
        RegionRole actor = BigBangRegions.getRoleResolver().resolveRole(region, player.getUUID());
        var online = player.getServer().getPlayerList().getPlayer(target);
        String name = online == null ? target.toString() : online.getGameProfile().getName();
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        cards.add(Map.of("id", "info", "label", name, "icon", "minecraft:player_head", "description", "Cargo: " + roleName(role)));
        boolean self = target.equals(player.getUUID());
        if (!self && actor.isAtLeast(RegionRole.LEADER)) {
            if (promotion(role) != role) action(cards, actions, "promote", "Promover", player, regionId, target, role, page, Operation.PROMOTE);
            if (demotion(role) != role) action(cards, actions, "demote", "Rebaixar", player, regionId, target, role, page, Operation.DEMOTE);
        }
        if (!self && actor.isAtLeast(RegionRole.MANAGER) && (actor != RegionRole.MANAGER || role == RegionRole.MEMBER)) {
            action(cards, actions, "remove", "Remover membro", player, regionId, target, role, page, Operation.REMOVE);
        }
        if (!self && actor == RegionRole.OWNER) {
            action(cards, actions, "transfer", "Solicitar transferência", player, regionId, target, role, page, Operation.TRANSFER);
        }
        RegionInvitePhone.add(cards, actions, "back", "Voltar", () -> reopen(player, regionId, page));
        if (!RegionInvitePhone.open(api, player, "Detalhes do membro", cards, actions,
                () -> RegionInvitePhone.hasAccess(player, regionId))) reopen(player, regionId, page);
    }

    private static void action(ArrayList<Map<String, String>> cards, Map<String, Runnable> actions,
                               String id, String label, ServerPlayer player, String regionId, UUID target,
                               RegionRole expected, int page, Operation operation) {
        RegionInvitePhone.add(cards, actions, id, label, () -> confirm(player, regionId, target, expected, page, operation, label));
    }

    private static void confirm(ServerPlayer player, String regionId, UUID target, RegionRole expected,
                                int page, Operation operation, String label) {
        var api = RegionInvitePhone.openMethod();
        Region current = BigBangRegions.getRegionCache().get(regionId);
        if (api == null || current == null || !RegionInvitePhone.hasAccess(player, regionId)
                || BigBangRegions.getRoleResolver().resolveRole(current, target) != expected) {
            player.sendSystemMessage(Component.literal("O cargo mudou. Atualize a lista de membros."));
            reopen(player, regionId, page);
            return;
        }
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        var online = player.getServer().getPlayerList().getPlayer(target);
        String name = online == null ? target.toString() : online.getGameProfile().getName();
        String description = name + " • " + roleName(expected) + switch (operation) {
            case PROMOTE -> " → " + roleName(promotion(expected));
            case DEMOTE -> " → " + roleName(demotion(expected));
            case REMOVE -> " • Perderá o acesso ao terreno.";
            case TRANSFER -> " • Passará a ser o dono se aceitar o convite.";
        };
        cards.add(Map.of("id", "info", "label", label + "?", "description", description, "icon", "minecraft:paper"));
        RegionInvitePhone.add(cards, actions, "confirm", "Confirmar", () -> execute(player, regionId, target, expected, page, operation));
        RegionInvitePhone.add(cards, actions, "back", "Voltar", () -> details(player, regionId, target, page));
        if (!RegionInvitePhone.open(api, player, "Confirmar alteração", cards, actions,
                () -> RegionInvitePhone.hasAccess(player, regionId))) reopen(player, regionId, page);
    }

    private static void execute(ServerPlayer player, String regionId, UUID target, RegionRole expected,
                                int page, Operation operation) {
        Region current = BigBangRegions.getRegionCache().get(regionId);
        if (current == null || !RegionInvitePhone.hasAccess(player, regionId)
                || BigBangRegions.getRoleResolver().resolveRole(current, target) != expected) {
            player.sendSystemMessage(Component.literal("O cargo mudou. Atualize a lista de membros."));
            reopen(player, regionId, page);
            return;
        }
        try {
            var service = BigBangRegions.getMembershipService();
            switch (operation) {
                case PROMOTE -> service.setRole(current, player.getUUID(), target, promotion(expected), false);
                case DEMOTE -> service.setRole(current, player.getUUID(), target, demotion(expected), false);
                case REMOVE -> service.removeMember(current, player.getUUID(), target, false);
                case TRANSFER -> {
                    RegionInvite invite = BigBangRegions.getInviteService().sendInvite(
                            current, player.getUUID(), target, RegionRole.OWNER, 86_400_000L);
                    RegionGuiHandler.sendInviteNotification(player.getServer().getPlayerList().getPlayer(target), invite);
                }
            }
            player.sendSystemMessage(Component.literal(operation == Operation.TRANSFER
                    ? "Pedido de transferência enviado." : "Membro atualizado."));
        } catch (RuntimeException error) {
            player.sendSystemMessage(Component.literal("Alteração indisponível: " + error.getMessage()));
        }
        reopen(player, regionId, page);
    }

    static String roleName(RegionRole role) {
        return switch (role) {
            case OWNER -> "Dono";
            case LEADER -> "Líder";
            case MANAGER -> "Gerente";
            case MEMBER -> "Membro";
            case VISITOR -> "Visitante";
        };
    }

    private static RegionRole promotion(RegionRole role) {
        return role == RegionRole.MEMBER ? RegionRole.MANAGER : role == RegionRole.MANAGER ? RegionRole.LEADER : role;
    }

    private static RegionRole demotion(RegionRole role) {
        return role == RegionRole.LEADER ? RegionRole.MANAGER : role == RegionRole.MANAGER ? RegionRole.MEMBER : role;
    }

    private static void reopen(ServerPlayer player, String regionId, int page) {
        if (open(player, regionId, page)) return;
        var region = BigBangRegions.getRegionCache().get(regionId);
        if (region != null && RegionInvitePhone.hasAccess(player, regionId)) RegionGuiHandler.openMembersMenu(player, region);
        else RegionInvitePhone.close(player);
    }
}
