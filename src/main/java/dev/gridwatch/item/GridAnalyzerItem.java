package dev.gridwatch.item;

import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.block.entity.MonitorBlockEntity;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.List;

public class GridAnalyzerItem extends Item {
    public GridAnalyzerItem(Properties props) {
        super(props);
    }

    public static int channel(ItemStack stack) {
        return stack.getOrDefault(ModRegistry.CHANNEL.get(), 1);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || !player.isSecondaryUseActive()) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (level.isClientSide()) {
            dev.gridwatch.client.ClientHooks.analyzerSneakUse(pos);
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = ctx.getItemInHand();
        var be = level.getBlockEntity(pos);
        GlobalPos gp = GlobalPos.of(level.dimension(), pos);
        if (be instanceof MonitorBlockEntity || be instanceof ControllerBlockEntity) {
            stack.set(ModRegistry.LINKED_GRID.get(), gp);
            stack.set(ModRegistry.LINKED_CONTROLLER.get(), be instanceof ControllerBlockEntity);
            player.displayClientMessage(Component.translatable("gridwatch.analyzer.linked", pos.toShortString()).withStyle(ChatFormatting.AQUA), true);
            return InteractionResult.CONSUME;
        }
        if (be instanceof DisplayBlockEntity display) {
            GlobalPos link = stack.get(ModRegistry.LINKED_GRID.get());
            if (link == null) {
                player.displayClientMessage(Component.translatable("gridwatch.analyzer.no_link").withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
            if (level.getBlockEntity(display.masterPos()) instanceof DisplayBlockEntity master) master.setLink(link);
            player.displayClientMessage(Component.translatable("gridwatch.analyzer.display_linked", link.pos().toShortString()).withStyle(ChatFormatting.AQUA), true);
            return InteractionResult.CONSUME;
        }
        boolean energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, null) != null;
        for (Direction d : Direction.values()) energy |= level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, d) != null;
        return energy ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /** Puts the block on the analyzer's wireless channel, or takes it off again. */
    public static void toggleChannel(Level level, GlobalPos gp, ItemStack stack, Player player) {
        WirelessLinks links = WirelessLinks.get(((ServerLevel) level).getServer());
        int ch = channel(stack);
        int result = links.toggle(gp, ch);
        GridManager.invalidate(gp);
        for (GlobalPos other : links.linkedTo(gp)) GridManager.invalidate(other);
        player.displayClientMessage(result == 0
                ? Component.translatable("gridwatch.analyzer.channel_removed", ch).withStyle(ChatFormatting.YELLOW)
                : Component.translatable("gridwatch.analyzer.channel_added", ch, links.memberCount(ch)).withStyle(ChatFormatting.GREEN), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isSecondaryUseActive()) {
            GlobalPos link = stack.get(ModRegistry.LINKED_GRID.get());
            if (link == null) return InteractionResultHolder.pass(stack);
            if (level.isClientSide()) dev.gridwatch.client.ClientHooks.openRemote(link, Boolean.TRUE.equals(stack.get(ModRegistry.LINKED_CONTROLLER.get())));
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        if (!level.isClientSide()) {
            int ch = channel(stack) % WirelessLinks.MAX_CHANNEL + 1;
            stack.set(ModRegistry.CHANNEL.get(), ch);
            player.displayClientMessage(Component.translatable("gridwatch.analyzer.channel", ch).withStyle(ChatFormatting.AQUA), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        GlobalPos link = stack.get(ModRegistry.LINKED_GRID.get());
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.channel", channel(stack)).withStyle(ChatFormatting.AQUA));
        if (link != null) tooltip.add(Component.translatable(Boolean.TRUE.equals(stack.get(ModRegistry.LINKED_CONTROLLER.get()))
                ? "gridwatch.analyzer.tooltip.link_controller" : "gridwatch.analyzer.tooltip.link", link.pos().toShortString(),
                link.dimension().location().toString()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.1").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.2").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.3").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.4").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.5").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("gridwatch.analyzer.tooltip.6").withStyle(ChatFormatting.DARK_GRAY));
    }
}
