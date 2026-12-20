/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.command;

import java.util.function.Predicate;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.Entity;

/**
 * Command requirements for Minecraft 26.4+, which rejects a plain lambda in
 * {@code requires(...)} ("Unsupported predicate") because the command tree is
 * also evaluated for suggestions. The check still goes through
 * fabric-permissions-api, so the permission nodes (and LuckPerms setups) are
 * the same as on the older lines; without a permissions mod it falls back to
 * the operator level.
 */
public final class CommandPermissions {
    private CommandPermissions() {
    }

    /**
     * {@code node}, or operator level 3 (admins) when no permissions mod answers.
     */
    public static Predicate<CommandSourceStack> admin(String node) {
        return PermissionPredicates.custom(context -> {
            CommandSourceStack source = context.orElse(PermissionContext.COMMAND_SOURCE_STACK, null);
            if (source != null) {
                return Permissions.check(source, node, PermissionLevel.ADMINS);
            }
            Entity entity = context.orElse(PermissionContext.ENTITY, null);
            if (entity != null) {
                return Permissions.check(entity, node, PermissionLevel.ADMINS);
            }
            return context.permissionLevel().isEqualOrHigherThan(PermissionLevel.ADMINS);
        }, false);
    }
}
