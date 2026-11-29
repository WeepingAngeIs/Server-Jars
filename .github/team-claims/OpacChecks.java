package dev.unyielding.bundlesmoke;

import net.minecraft.server.level.ServerPlayer;
import xaero.pac.common.server.api.OpenPACServerAPI;
import static xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions.FULL_ACCESS;

/** Loaded only by the OPAC-present case. Claims belong to the two real players throughout. */
final class OpacChecks {
    private static final int OWNER_X = 7, VISITOR_X = 8, Z = 6;
    private static final java.util.UUID OUTSIDER = java.util.UUID.fromString("44b71692-46fc-4275-b808-ef262c6a008c");
    static void claim(ServerPlayer owner, ServerPlayer visitor) {
        var manager = OpenPACServerAPI.get(owner.getServer()).getServerClaimsManager();
        var dim = owner.level().dimension().location();
        manager.claim(dim, owner.getUUID(), 0, OWNER_X, Z, false);
        manager.claim(dim, visitor.getUUID(), 0, VISITOR_X, Z, false);
    }
    static void check(ServerPlayer owner, ServerPlayer visitor, boolean shared) {
        var api = OpenPACServerAPI.get(owner.getServer());
        var dim = owner.level().dimension().location();
        var protect = api.getChunkProtection();
        var claims = api.getServerClaimsManager();
        BundleSmoke.require(claims.get(dim, OWNER_X, Z).getPlayerId().equals(owner.getUUID()), "Owner's land changed owner");
        BundleSmoke.require(claims.get(dim, VISITOR_X, Z).getPlayerId().equals(visitor.getUUID()), "Visitor's land changed owner");
        BundleSmoke.require(protect.hasChunkAccess(owner, dim, OWNER_X, Z), "Owner lost own access");
        BundleSmoke.require(protect.hasChunkAccess(visitor, dim, OWNER_X, Z) == shared, "Visitor access should be " + shared);
        BundleSmoke.require(protect.hasChunkAccess(owner, dim, VISITOR_X, Z) == shared, "Reciprocal access should be " + shared);
        BundleSmoke.require(!protect.hasChunkAccess(OUTSIDER, dim, OWNER_X, Z), "Unrelated player got access");
        BundleSmoke.require(api.getPartyManager().getPartyByMember(owner.getUUID()) == null
                && api.getPartyManager().getPartyByMember(visitor.getUUID()) == null, "A duplicate OPAC party was created");
    }
    static void privateClaim(ServerPlayer owner, ServerPlayer visitor) {
        var api = OpenPACServerAPI.get(owner.getServer());
        var config = api.getPlayerConfigManager().getLoadedConfig(owner.getUUID());
        String previous = config.getEffective(FULL_ACCESS);
        config.tryToSet(FULL_ACCESS, "N");
        BundleSmoke.require("N".equals(config.getEffective(FULL_ACCESS)), "Test could not select private claim access");
        var dim = owner.level().dimension().location();
        BundleSmoke.require(!api.getChunkProtection().hasChunkAccess(visitor, dim, OWNER_X, Z), "Private claim allowed party");
        BundleSmoke.require(api.getChunkProtection().hasChunkAccess(owner, dim, VISITOR_X, Z), "Private claim changed the other player's rules");
        config.tryToReset(FULL_ACCESS);
        BundleSmoke.require(previous.equals(config.getEffective(FULL_ACCESS)), "Default claim rule failed to restore");
        check(owner, visitor, true);
    }
}
