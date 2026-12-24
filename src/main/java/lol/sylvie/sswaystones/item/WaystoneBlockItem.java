/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.item;

import eu.pb4.polymer.core.api.item.PolymerItem;
import eu.pb4.polymer.core.api.item.PolymerItemUtils;
import java.util.List;
import lol.sylvie.sswaystones.block.WaystoneBlock;
import lol.sylvie.sswaystones.block.WaystoneStyle;
import lol.sylvie.sswaystones.storage.WaystoneStorage;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.context.BlockPlaceContext;

public class WaystoneBlockItem extends BlockItem implements PolymerItem {
    private final WaystoneStyle style;

    public WaystoneBlockItem(WaystoneBlock block, Properties settings) {
        super(block, settings);
        this.style = block.getStyle();
    }

    public WaystoneStyle getStyle() {
        return style;
    }

    // The block used to be placed first and registered second, so a placement
    // refused for the permission or the limit still left a waystone block with
    // no owner, which went to the next player who clicked it
    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            WaystoneStorage storage = WaystoneStorage.getServerState(player.level().getServer());
            if (!storage.mayCreate(player)) {
                player.containerMenu.sendAllDataToRemote(); // the client already took one from the stack
                return InteractionResult.FAIL;
            }
        }
        return super.place(context);
    }

    @Override
    public Item getPolymerItem(ItemStack itemStack, PacketContext packetContext) {
        return style.getWall().asItem();
    }

    @Override
    public ItemStack getPolymerItemStack(ItemStack itemStack, TooltipFlag tooltipType, PacketContext context,
            HolderLookup.Provider lookup) {
        ItemStack out = PolymerItemUtils.createItemStack(itemStack, tooltipType, context, lookup);
        out.set(DataComponents.ITEM_MODEL, style.getWallId());
        out.set(DataComponents.CUSTOM_MODEL_DATA,
                new CustomModelData(List.of(), List.of(), List.of(style.getId().toString()), List.of()));
        return out;
    }
}
