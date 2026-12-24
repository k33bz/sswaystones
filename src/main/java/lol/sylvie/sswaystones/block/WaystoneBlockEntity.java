/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.block;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import java.awt.*;
import java.util.Random;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.storage.WaystoneRecord;
import lol.sylvie.sswaystones.storage.WaystoneStorage;
import lol.sylvie.sswaystones.util.HashUtil;
import lol.sylvie.sswaystones.util.WaystoneColors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public class WaystoneBlockEntity extends BlockEntity {
    private static final Random RANDOM = new Random();
    private final ElementHolder holder = new ElementHolder();
    private ChunkAttachment attachment;

    public TextDisplayElement nameDisplay = null;
    public ItemDisplayElement eyeDisplay = null;

    public WaystoneRecord waystone;
    private String hash; // of this position, worked out once
    // Set by a structure template: the kind of landmark this waystone
    // generated in (see Landmarks). Empty for every other waystone
    private String landmark = "";

    public WaystoneBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.WAYSTONE_BLOCK_ENTITY, pos, state);
    }

    public String getLandmark() {
        return landmark;
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.landmark = input.getStringOr("landmark", "");
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!this.landmark.isEmpty())
            output.putString("landmark", this.landmark);
    }

    public static void tick(Level world, WaystoneBlockEntity waystoneEntity) {
        WaystoneRecord record = waystoneEntity.getThisWaystone(world);
        boolean waystoneOwned = record != null;
        boolean wantName = waystoneOwned && !record.getAccessSettings().isNameHidden();

        // Create the display itself, again if hide-name changed
        if (waystoneEntity.eyeDisplay == null || wantName != (waystoneEntity.nameDisplay != null)) {
            waystoneEntity.createHologramDisplay(world);
        }

        // Eye rotation
        // We use game time instead of just adding yaw because the display is recreated
        // when a waystone is discovered
        // and it would reset jarringly if it wasn't separate from the display objects
        waystoneEntity.eyeDisplay.setYaw(((world.getGameTime() + waystoneEntity.hashCode()) % 90) * 4);

        ChatFormatting color = ChatFormatting.RESET;
        if (waystoneOwned) {
            // Team coloring
            String teamName = record.getAccessSettings().getTeam();
            if (!teamName.isEmpty()) {
                PlayerTeam team = world.getScoreboard().getPlayerTeam(teamName);
                if (team != null) {
                    color = team.getColor();
                }
            }

            // ItemStack has no equals, so setting the same icon again re-sent
            // it to every player in range, every tick, for every waystone
            ItemStack displayIcon = getDisplayIcon(world.getServer(), record);
            if (!ItemStack.matches(waystoneEntity.eyeDisplay.getItem(), displayIcon))
                waystoneEntity.eyeDisplay.setItem(displayIcon);

            if (waystoneEntity.nameDisplay == null)
                return;

            // Same colour as in the viewer list
            TextColor nameColor = WaystoneColors.nameColor(record, world.getScoreboard());
            waystoneEntity.nameDisplay
                    .setText(record.getWaystoneText().copy().withStyle(style -> style.withColor(nameColor)));

            // Bob up and down
            double y = (Math.sin((double) System.currentTimeMillis() / 1000) / 32) + 1.55d;
            waystoneEntity.nameDisplay.setOffset(new Vec3(0, y, 0));
        }

        // Particles
        if (RANDOM.nextInt(0, waystoneOwned ? 20 : 10) == 0 && world instanceof ServerLevel serverWorld) {
            Vec3 pos = waystoneEntity.getBlockPos().getBottomCenter().add(0, 1, 0);
            Integer colorValue = color.getColor();

            boolean noTeam = color == ChatFormatting.RESET || colorValue == null;
            ParticleOptions options = noTeam ? ParticleTypes.PORTAL : new DustParticleOptions(colorValue, 1f);

            serverWorld.sendParticles(options, pos.x(), pos.y(), pos.z(), 8, 0.1d, 0.1d, 0.1d, 0.1d);
        }
    }

    private @Nullable WaystoneRecord getThisWaystone(Level world) {
        if (world.isClientSide())
            return null;
        assert world.getServer() != null; // World can't be client.

        // Grab waystone if it isn't there
        if (this.waystone == null) {
            if (this.hash == null)
                this.hash = HashUtil.getHash(worldPosition, world.dimension());
            WaystoneStorage storage = WaystoneStorage.getServerState(world.getServer());
            this.waystone = storage.getWaystone(this.hash);
        }

        // This can still be null!
        return this.waystone;
    }

    public static ItemStack getDisplayIcon(MinecraftServer server, @Nullable WaystoneRecord record) {
        ItemStack iconStack = Waystones.configuration.getInstance().physicalIconDisplay && record != null
                ? record.getIconOrHead(server)
                : Items.ENDER_EYE.getDefaultInstance();
        iconStack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return iconStack;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null)
            WaystoneBlock.onRemoved(level, pos);
    }

    public void createHologramDisplay(Level world) {
        this.removeDisplay();

        WaystoneRecord record = getThisWaystone(world);
        boolean exists = record != null;

        // Eye display
        ItemStack glowingEnderPearl = Items.ENDER_PEARL.getDefaultInstance();
        glowingEnderPearl.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

        ItemStack stack = exists ? getDisplayIcon(world.getServer(), record) : glowingEnderPearl;
        eyeDisplay = new ItemDisplayElement(stack);
        eyeDisplay.setOffset(new Vec3(0, 1.125, 0));
        eyeDisplay.setScale(new Vector3f(0.75f, 0.75f, 0.75f));
        eyeDisplay.setInterpolationDuration(1);

        holder.addElement(eyeDisplay);

        // Waystone name display
        if (exists && !record.getAccessSettings().isNameHidden()) {
            nameDisplay = new TextDisplayElement();

            nameDisplay.setText(record.getWaystoneText());
            nameDisplay.setTextAlignment(Display.TextDisplay.Align.CENTER);
            nameDisplay.setBillboardMode(Display.BillboardConstraints.CENTER);

            holder.addElement(nameDisplay);
        }

        attachment = (ChunkAttachment) ChunkAttachment.ofTicking(holder, (ServerLevel) world, worldPosition);
    }

    public void removeDisplay() {
        if (eyeDisplay != null) {
            holder.removeElement(eyeDisplay);
            eyeDisplay = null;
        }
        if (nameDisplay != null) {
            holder.removeElement(nameDisplay);
            nameDisplay = null;
        }
        if (attachment != null) {
            attachment.destroy();
            attachment = null;
        }
    }
}
