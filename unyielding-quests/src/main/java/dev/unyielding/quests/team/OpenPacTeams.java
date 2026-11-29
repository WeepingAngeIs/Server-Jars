package dev.unyielding.quests.team;

import dev.unyielding.quests.UnyieldingQuests;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import xaero.pac.common.event.api.v2.OPACServerAddonRegisterEvent;
import xaero.pac.common.server.parties.system.api.v2.IPlayerPartySystemAPI;

/** OPAC compares the party objects by identity. Return the roster already owned by TeamManager. */
final class OpenPacTeams implements IPlayerPartySystemAPI<Team> {
    static void listen() {
        NeoForge.EVENT_BUS.addListener(OpenPacTeams::register);
    }

    private static void register(OPACServerAddonRegisterEvent event) {
        event.getPartySystemManagerAPI().register(UnyieldingQuests.MODID, new OpenPacTeams());
    }

    @Override
    public Team getPartyByMember(UUID player) {
        Team team = TeamManager.teamOf(player);
        return team != null && team.isParty() && team.isMember(player) ? team : null;
    }

    @Override
    public Team getPartyByOwner(UUID player) {
        Team team = getPartyByMember(player);
        return team != null && player.equals(team.owner) ? team : null;
    }

    @Override public boolean isPlayerAllying(UUID player, UUID other) { return false; }
    @Override public boolean isPermittedToPartyClaim(UUID player) { return getPartyByOwner(player) != null; }
    @Override public boolean canEditPartyConfig(UUID player) { return getPartyByOwner(player) != null; }
    @Override public boolean canCreatePartyConfigGroups(UUID player) { return canEditPartyConfig(player); }
    @Override public boolean canIncludeGroupsInPartyConfigGroups(UUID player) { return canEditPartyConfig(player); }
    @Override public boolean canIncludePlayersInPartyConfigGroups(UUID player) { return canEditPartyConfig(player); }
    @Override public UUID getOwner(Team team) { return team.owner; }
    @Override public Component getName(Team team) { return Component.literal(team.name); }
    @Override public int getMemberCount(Team team) { return team.members.size(); }
    @Override public int getColor(Team team) { return team.color; }
}
