/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.block;

import com.mojang.serialization.MapCodec;
import eu.pb4.polymer.core.api.block.PolymerBlock;
import lol.sylvie.sswaystones.Waystones;
import lol.sylvie.sswaystones.gui.ViewerUtil;
import lol.sylvie.sswaystones.storage.PlayerData;
import lol.sylvie.sswaystones.storage.WaystoneRecord;
import lol.sylvie.sswaystones.storage.WaystoneStorage;
import lol.sylvie.sswaystones.util.HashUtil;
import lol.sylvie.sswaystones.worldgen.Landmarks;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class WaystoneBlock extends BaseEntityBlock implements PolymerBlock {
    private final WaystoneStyle style;
    private final BlockState blockState;
    public WaystoneBlock(WaystoneStyle style, Properties settings) {
        super(settings);
        this.style = style;
        this.blockState = style.getWall().defaultBlockState().setValue(WallBlock.UP, true)
                .setValue(WallBlock.EAST, WallSide.LOW).setValue(WallBlock.WEST, WallSide.LOW)
                .setValue(WallBlock.NORTH, WallSide.LOW).setValue(WallBlock.SOUTH, WallSide.LOW);
    }

    public WaystoneStyle getStyle() {
        return style;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec((settings) -> new WaystoneBlock(style, settings));
    }

    // Visuals
    @Override
    public BlockState getPolymerBlockState(BlockState state, PacketContext packetContext) {
        return this.blockState;
    }

    // TODO: Is this a Polymer thing or a me thing?
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return this.blockState.getCollisionShape(level, pos, context);
    }

    // Should be indestructible by TNT, also lets me ignore some edge cases.
    @Override
    public float getExplosionResistance() {
        return 1200;
    }

    private static WaystoneRecord createWaystone(BlockPos pos, Level world, ServerPlayer player) {
        assert world.getServer() != null;
        WaystoneStorage storage = WaystoneStorage.getServerState(world.getServer());
        return storage.createWaystone(pos, world, player);
    }

    private static WaystoneRecord getWaystone(BlockPos pos, ServerLevel world) {
        WaystoneStorage storage = WaystoneStorage.getServerState(world.getServer());
        return storage.getWaystone(HashUtil.getHash(pos, world.dimension()));
    }

    // Placing & breaking
    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);

        if (world.isClientSide() || placer == null)
            return;
        if (!(placer instanceof ServerPlayer player))
            return;
        createWaystone(pos, world, player);
    }

    public static void onRemoved(Level world, BlockPos pos) {
        MinecraftServer server = world.getServer();
        assert server != null;

        WaystoneStorage storage = WaystoneStorage.getServerState(server);
        WaystoneRecord record = getWaystone(pos, (ServerLevel) world);

        if (world.getBlockEntity(pos) instanceof WaystoneBlockEntity waystoneBlockEntity) {
            waystoneBlockEntity.removeDisplay();
        }

        if (record != null)
            storage.destroyWaystone(record);
    }

    // The landmark marker a structure template left on this waystone, or ""
    private static String landmarkAt(BlockGetter world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof WaystoneBlockEntity entity ? entity.getLandmark() : "";
    }

    // Whether this waystone generated in a landmark and landmarks are public
    private static boolean isPublicLandmark(BlockGetter world, BlockPos pos) {
        return Waystones.configuration.getInstance().publicLandmarks && Landmarks.isLandmark(landmarkAt(world, pos));
    }

    // A server-owned waystone can only be broken by someone who may make one.
    // So can a landmark's waystone that nobody has found yet: it will be
    // server-owned, and until then it was a free waystone for whoever mined it
    public static boolean mayBreak(Level world, Player player, BlockPos pos) {
        if (!(world instanceof ServerLevel serverLevel))
            return true;
        WaystoneRecord record = getWaystone(pos, serverLevel);
        boolean serverOwned = record != null
                ? record.getAccessSettings().isServerOwned()
                : isPublicLandmark(world, pos);
        return !serverOwned || Permissions.check(player, "sswaystones.create.server", PermissionLevel.ADMINS);
    }

    // Stops the mining animation in survival. Creative mode breaks blocks
    // without ever asking for the destroy progress, so the rule itself is
    // enforced by the block-break event registered in Waystones
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        if (world instanceof Level level && !mayBreak(level, player, pos))
            return 0;
        return super.getDestroyProgress(state, player, world, pos);
    }

    // Open GUI
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer)
            return use(serverPlayer, world, pos);
        return super.useWithoutItem(state, world, pos, player, hit);
    }

    // What right-clicking the waystone at pos does. Also behind the test
    // harness hook, which has no way to click a block
    public static InteractionResult use(ServerPlayer serverPlayer, Level world, BlockPos pos) {
        MinecraftServer server = serverPlayer.level().getServer();
        WaystoneStorage storage = WaystoneStorage.getServerState(server);
        PlayerData playerData = WaystoneStorage.getPlayerState(serverPlayer);

        // Make sure we remember it!
        String waystoneHash = HashUtil.getHash(pos, world.dimension());
        WaystoneRecord record = storage.getWaystone(waystoneHash);

        boolean newlyCreated = false;
        if (record == null) {
            // A landmark's waystone goes to the server, any other
            // unclaimed one to the player who found it
            WaystoneRecord newWaystone = isPublicLandmark(world, pos)
                    ? storage.registerLandmark(pos, world, serverPlayer, landmarkAt(world, pos))
                    : storage.claimWaystone(pos, world, serverPlayer);
            if (newWaystone == null)
                return InteractionResult.FAIL;
            record = newWaystone;
            newlyCreated = true;
        }

        if (!playerData.hasDiscovered(waystoneHash) || newlyCreated) {
            playerData.discover(waystoneHash);
            serverPlayer.sendSystemMessage(Component
                    .translatable("message.sswaystones.discovered",
                            record.getWaystoneText().copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }

        ViewerUtil.openFromInteraction(serverPlayer, record);
        return InteractionResult.SUCCESS;
    }

    // Block entity
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WaystoneBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state,
            BlockEntityType<T> type) {
        if (type.equals(ModBlocks.WAYSTONE_BLOCK_ENTITY)) {
            return (tickerWorld, pos, tickerState, blockEntity) -> WaystoneBlockEntity.tick(tickerWorld,
                    (WaystoneBlockEntity) blockEntity);
        }
        return null;
    }
}
