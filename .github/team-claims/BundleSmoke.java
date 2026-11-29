package dev.unyielding.bundlesmoke;

import dev.unyielding.quests.team.TeamManager;
import dev.unyielding.quests.tutorial.TutorialManager;
import java.nio.file.*;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("uq_bundle_smoke")
public final class BundleSmoke {
    private static final String phase = System.getenv("CLAIM_PHASE");
    private static boolean done, requested;
    private static int stage, waited;
    public BundleSmoke() { NeoForge.EVENT_BUS.addListener(this::tick); }
    static Path control(String file) { return Path.of("/tmp/uq-team-claims", phase, file); }
    static void require(boolean ok, String detail) { if (!ok) throw new AssertionError(detail); }
    static void fail(Throwable error) {
        error.printStackTrace();
        try {
            Files.writeString(Path.of(System.getenv("UQ_RESULT_FILE")), "failed: " + error + "\n");
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }
    private static void advance(String message) throws Exception {
        Files.writeString(control("checks.txt"), message + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        stage++;
        waited = 0;
        requested = false;
    }
    private static boolean click(String who, String action) throws Exception {
        String value = stage + " " + action;
        if (!requested) {
            Path temp = control(who + ".tmp");
            Files.writeString(temp, value);
            Files.move(temp, control(who + ".request"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            requested = true;
        }
        Path ack = control(who + ".ack");
        return Files.exists(ack) && value.equals(Files.readString(ack));
    }
    private static void guide(ServerPlayer player, boolean opac) throws Exception {
        var pages = TutorialManager.payload(player).getList("pages", Tag.TAG_COMPOUND);
        boolean found = false;
        boolean friends = false;
        for (var value : pages) {
            var page = (CompoundTag) value;
            if (page.getString("id").equals("friends")) friends = page.toString().contains("Inventory → Teams");
            if (page.getString("id").equals("claims")) {
                found = true;
                String help = page.toString();
                for (String term : new String[]{"Inventory → Teams", "Teams → Invite", "Teams → Join → Accept", "/oclaims claim"})
                    require(help.contains(term), "Non-op guide is missing " + term);
                require(!help.contains("/oparties"), "Obsolete party commands in curated guide");
            }
        }
        require(friends && found == opac, "Expected friends and appropriate claims guide pages");
        var file = Path.of("config/unyieldingquests/tutorial.json");
        require(Files.exists(file.resolveSibling("tutorial.json.before-team-claims")), "Existing guide backup missing");
        var guide = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        require(guide.get("schema_version").getAsInt() == 3, "Existing guide was not upgraded");
        var quest = dev.unyielding.quests.quest.QuestManager.file.quests.get(0x0CC82D42835D8A32L);
        require(quest != null && quest.desc.stream().anyMatch(s -> s.contains("&bTeams"))
                && quest.desc.stream().noneMatch(s -> s.contains("/oparties")), "Claim quest does not teach Teams");
        require(quest.desc.contains("Custom server quest note.") == opac, "Expected custom wording only for the external quest book");
    }
    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        var server = event.getServer();
        var owner = server.getPlayerList().getPlayerByName("Dev");
        var visitor = server.getPlayerList().getPlayerByName("Visitor");
        if (owner == null || visitor == null) return;
        try {
            boolean opac = ModList.get().isLoaded("openpartiesandclaims");
            boolean restart = "restart".equals(phase);
            require(++waited < 1800, "Timed out at Teams step " + stage);
            if (stage == 0) {
                require(opac == !"without".equals(phase), "OPAC runtime classpath mismatch");
                require(!owner.hasPermissions(2) && !visitor.hasPermissions(2), "Test players must be ordinary players");
                guide(visitor, opac);
                if (opac && !restart) OpacChecks.claim(owner, visitor);
                if (opac) OpacChecks.check(owner, visitor, restart);
                advance(restart ? "Saved party and both personal claims still grant access after restart" : "Guide migrated and solo players have no shared access");
                if (restart) stage = 10;
                return;
            }
            var team = TeamManager.teamOf(owner.getUUID());
            boolean member = team != null && team.isParty() && team.isMember(visitor.getUUID());
            boolean invited = team != null && TeamManager.data().invites.getOrDefault(team.id, Map.of()).containsKey(visitor.getUUID());
            switch (stage) {
                case 1 -> { if (click("Dev", "Create") && team != null && team.isParty()) advance("Created Garden using the inventory Teams button"); }
                case 2, 4, 7, 11 -> {
                    if (click("Dev", "Invite") && invited) {
                        if (opac) OpacChecks.check(owner, visitor, false);
                        advance("Invite alone grants no claim access");
                    }
                }
                case 3 -> {
                    if (click("Visitor", "Decline") && !invited) {
                        if (opac) OpacChecks.check(owner, visitor, false);
                        advance("Declined invite grants no access");
                    }
                }
                case 5, 8, 12 -> {
                    if (click("Visitor", "Accept") && member) {
                        if (opac) OpacChecks.check(owner, visitor, true);
                        if (stage == 5 && opac) OpacChecks.privateClaim(owner, visitor);
                        advance("Accepted in Teams; checked reciprocal access and independent claim rules");
                    }
                }
                case 6 -> {
                    if (click("Visitor", "Leave") && !member) {
                        if (opac) OpacChecks.check(owner, visitor, false);
                        advance("Leaving through Teams revokes access");
                    }
                }
                case 9 -> finish("Teams create/invite/decline/accept/leave/rejoin with two real players");
                case 10 -> {
                    if (click("Dev", "Kick") && !member) {
                        OpacChecks.check(owner, visitor, false);
                        advance("Owner removed visitor through Teams; reciprocal access revoked");
                    }
                }
                case 13 -> {
                    require(TeamManager.disband(owner) == null && TeamManager.confirm(owner, "", "") == null, "Disband confirmation failed");
                    OpacChecks.check(owner, visitor, false);
                    advance("Disband revoked party-derived access; both original owners kept their land");
                    finish("Restart, kick, rejoin and disband");
                }
            }
        } catch (Throwable error) {
            done = true;
            fail(error);
        }
    }
    private static void finish(String result) throws Exception {
        done = true;
        Files.writeString(Path.of(System.getenv("UQ_RESULT_FILE")), "passed: " + result + "\n");
    }
}
