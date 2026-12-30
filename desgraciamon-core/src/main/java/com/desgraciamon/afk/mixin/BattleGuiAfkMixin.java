package com.desgraciamon.afk.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleActionSelection;
import com.desgraciamon.afk.AfkBattleClientBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BattleGUI.class)
public class BattleGuiAfkMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"))
    private void onBattleGuiMouseClicked(
        double mouseX,
        double mouseY,
        int button,
        CallbackInfoReturnable<Boolean> cir
    ) {
        AfkBattleClientBridge.notifyBattleInteraction();
    }

    @Inject(
        method = "changeActionSelection(Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleActionSelection;)V",
        at = @At("HEAD"),
        remap = false
    )
    private void onBattleGuiChangeSelection(BattleActionSelection selection, CallbackInfo ci) {
        AfkBattleClientBridge.notifyBattleInteraction();
    }
}
