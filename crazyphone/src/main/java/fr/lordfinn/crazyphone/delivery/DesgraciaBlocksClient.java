package fr.lordfinn.crazyphone.delivery;

//? if fabric && >=1.20.5 {
/*import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.BuyPayload;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.CatalogPayload;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.CategoryDto;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.RequestPayload;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.ResultPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.Collections;
import java.util.List;

// Client-only networking receivers, cache, and UI feedback for DesgraciaBlocks.
// Kept strictly separate from DesgraciaBlocksNetwork so dedicated servers never load client classes.
public final class DesgraciaBlocksClient {
    public static volatile String vendorName = "DesgraciaBlocks";
    public static volatile long balance = 0L;
    public static volatile List<CategoryDto> categories = Collections.emptyList();
    public static volatile boolean loaded = false;
    public static volatile int cacheVersion = 0;
    public static volatile boolean lastSuccess = true;
    public static volatile String lastMessage = "";
    public static volatile long lastMessageTimeMs = 0L;
    public static volatile Runnable onUpdate = null;

    private DesgraciaBlocksClient() {
    }

    public static void registerClient() {
        ClientPlayNetworking.registerGlobalReceiver(CatalogPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    vendorName = payload.vendorName();
                    balance = payload.balance();
                    categories = payload.categories();
                    loaded = true;
                    cacheVersion++;
                    Runnable cb = onUpdate;
                    if (cb != null) {
                        cb.run();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(ResultPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    balance = payload.balance();
                    lastSuccess = payload.success();
                    lastMessage = payload.message();
                    lastMessageTimeMs = System.currentTimeMillis();
                    cacheVersion++;
                    Minecraft mc = context.client();
                    if (mc != null && mc.getSoundManager() != null) {
                        if (payload.success()) {
                            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.15f, 0.55f));
                        } else {
                            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0f, 0.7f));
                        }
                    }
                    Runnable cb = onUpdate;
                    if (cb != null) {
                        cb.run();
                    }
                }));
    }

    public static void requestCatalog() {
        if (ClientPlayNetworking.canSend(RequestPayload.TYPE)) {
            ClientPlayNetworking.send(RequestPayload.INSTANCE);
        } else {
            showLocalStatus(false, "El servidor no soporta DesgraciaBlocks.");
        }
    }

    public static void buy(String itemId, int amount) {
        if (ClientPlayNetworking.canSend(BuyPayload.TYPE)) {
            ClientPlayNetworking.send(new BuyPayload(itemId, amount));
        } else {
            showLocalStatus(false, "El servidor no soporta compras remotas.");
        }
    }

    public static void showLocalStatus(boolean success, String message) {
        lastSuccess = success;
        lastMessage = message;
        lastMessageTimeMs = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null && !success) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0f, 0.7f));
        }
        Runnable cb = onUpdate;
        if (cb != null) {
            cb.run();
        }
    }

    public static void clearStatus() {
        lastMessage = "";
        lastMessageTimeMs = 0L;
    }
}
*///?}
