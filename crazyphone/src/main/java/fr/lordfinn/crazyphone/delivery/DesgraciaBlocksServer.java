package fr.lordfinn.crazyphone.delivery;

//? if fabric && >=1.20.5 {
/*import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.CatalogPayload;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.CategoryDto;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.OfferDto;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.ResultPayload;
import fr.lordfinn.crazyphone.item.CrazyPhoneItem;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Standalone server-side handler for DesgraciaBlocks.
// Reads the exact same JSON files as the block merchant NPC (/economia vendedor):
//   config/desgraciamon4_economy/builder_shop.json
//   config/desgraciamon4_economy/builder_vendor.json
// And integrates with CobbleDollars directly via reflection (no dependency on desgraciamon-core).
public final class DesgraciaBlocksServer {
    private static final Logger LOGGER = LoggerFactory.getLogger("crazyphone-desgraciablocks");
    private static final File SHOP_FILE = new File("config/desgraciamon4_economy/builder_shop.json");
    private static final File VENDOR_FILE = new File("config/desgraciamon4_economy/builder_vendor.json");
    private static final String COBBLEDOLLARS_API = "fr.harmex.cobbledollars.common.utils.extensions.PlayerExtensionKt";
    private static final int MAX_AMOUNT_PER_ORDER = 576; // 9 stacks max per single order
    private static final int MAIN_INVENTORY_SIZE = 36;
    private static final String DEFAULT_VENDOR_NAME = "Maestro Constructor";
    private static final NumberFormat NUM_FMT = NumberFormat.getIntegerInstance(Locale.US);

    private static volatile List<CategoryDto> cachedCategories = Collections.emptyList();
    private static volatile long cachedShopLastModified = -2L;
    private static volatile String cachedVendorName = DEFAULT_VENDOR_NAME;
    private static volatile long cachedVendorLastModified = -2L;

    private DesgraciaBlocksServer() {
    }

    // ---- Catalog & vendor config sync ----

    public static synchronized List<CategoryDto> getCatalog(boolean forceReload) {
        long lastMod = SHOP_FILE.exists() ? SHOP_FILE.lastModified() : -1L;
        if (!forceReload && lastMod == cachedShopLastModified) {
            return cachedCategories;
        }
        cachedShopLastModified = lastMod;
        if (!SHOP_FILE.exists()) {
            LOGGER.warn("DesgraciaBlocks: builder_shop.json no encontrado en {}", SHOP_FILE.getAbsolutePath());
            cachedCategories = Collections.emptyList();
            return cachedCategories;
        }
        List<CategoryDto> categories = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(SHOP_FILE), StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonArray()) {
                LOGGER.warn("DesgraciaBlocks: builder_shop.json no tiene formato de arreglo JSON en la raíz.");
                cachedCategories = Collections.emptyList();
                return cachedCategories;
            }
            JsonArray rootArray = parsed.getAsJsonArray();
            for (JsonElement element : rootArray) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject obj = element.getAsJsonObject();
                for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                    String catName = entry.getKey();
                    if (!entry.getValue().isJsonArray()) {
                        continue;
                    }
                    JsonArray offersArray = entry.getValue().getAsJsonArray();
                    List<OfferDto> offers = new ArrayList<>();
                    for (JsonElement offerEl : offersArray) {
                        if (!offerEl.isJsonObject()) {
                            continue;
                        }
                        JsonObject offerObj = offerEl.getAsJsonObject();
                        if (!offerObj.has("item") || !offerObj.has("price")) {
                            continue;
                        }
                        String itemId = offerObj.get("item").getAsString();
                        long price = offerObj.get("price").getAsLong();
                        if (price <= 0L) {
                            continue;
                        }
                        ResourceLocation rl = ResourceLocation.tryParse(itemId);
                        if (rl == null) {
                            continue;
                        }
                        Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
                        if (item == null || item == Items.AIR) {
                            continue;
                        }
                        offers.add(new OfferDto(rl.toString(), price));
                    }
                    if (!offers.isEmpty()) {
                        categories.add(new CategoryDto(catName, offers));
                    }
                }
            }
            LOGGER.info("DesgraciaBlocks: cargadas {} categorías desde builder_shop.json.", categories.size());
        } catch (Throwable t) {
            LOGGER.error("DesgraciaBlocks: error al leer builder_shop.json", t);
            categories = Collections.emptyList();
        }
        cachedCategories = Collections.unmodifiableList(categories);
        return cachedCategories;
    }

    public static synchronized String getVendorName(boolean forceReload) {
        long lastMod = VENDOR_FILE.exists() ? VENDOR_FILE.lastModified() : -1L;
        if (!forceReload && lastMod == cachedVendorLastModified) {
            return cachedVendorName;
        }
        cachedVendorLastModified = lastMod;
        String name = DEFAULT_VENDOR_NAME;
        if (VENDOR_FILE.exists()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(VENDOR_FILE), StandardCharsets.UTF_8)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                if (parsed.isJsonObject() && parsed.getAsJsonObject().has("vendorName")) {
                    String candidate = parsed.getAsJsonObject().get("vendorName").getAsString();
                    if (candidate != null && !candidate.isBlank()) {
                        name = candidate.trim();
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("DesgraciaBlocks: error al leer builder_vendor.json: {}", t.getMessage());
            }
        }
        cachedVendorName = name;
        return cachedVendorName;
    }

    private static OfferDto findOffer(List<CategoryDto> categories, String itemId) {
        for (CategoryDto cat : categories) {
            for (OfferDto offer : cat.offers()) {
                if (offer.itemId().equals(itemId)) {
                    return offer;
                }
            }
        }
        return null;
    }

    public static void sendCatalog(ServerPlayer player) {
        if (!hasCrazyPhone(player)) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Necesitas un CrazyPhone en tu inventario.", balanceAsLong(player)));
            return;
        }
        List<CategoryDto> catalog = getCatalog(false);
        String vendor = getVendorName(false);
        long balance = balanceAsLong(player);
        ServerPlayNetworking.send(player, new CatalogPayload(vendor, balance, catalog));
    }

    public static int reloadAndBroadcast(MinecraftServer server) {
        List<CategoryDto> catalog = getCatalog(true);
        String vendor = getVendorName(true);
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (ServerPlayNetworking.canSend(player, CatalogPayload.TYPE)) {
                    ServerPlayNetworking.send(player, new CatalogPayload(vendor, balanceAsLong(player), catalog));
                }
            }
        }
        return catalog.size();
    }

    // ---- Purchase & strict inventory validation ----

    public static void handleBuy(ServerPlayer player, String itemId, int rawAmount) {
        if (!hasCrazyPhone(player)) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Necesitas un CrazyPhone en tu inventario.", balanceAsLong(player)));
            return;
        }

        if (rawAmount < 1 || rawAmount > MAX_AMOUNT_PER_ORDER) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Cantidad inválida (1-" + MAX_AMOUNT_PER_ORDER + ").", balanceAsLong(player)));
            return;
        }

        // Always check for live changes to builder_shop.json before validating offer & price
        List<CategoryDto> catalog = getCatalog(false);
        OfferDto offer = findOffer(catalog, itemId);
        if (offer == null) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Este bloque ya no está en venta.", balanceAsLong(player)));
            // Push fresh catalog so client updates immediately
            ServerPlayNetworking.send(player, new CatalogPayload(getVendorName(false), balanceAsLong(player), catalog));
            return;
        }

        ResourceLocation rl = ResourceLocation.tryParse(offer.itemId());
        Item item = rl != null ? BuiltInRegistries.ITEM.getOptional(rl).orElse(null) : null;
        if (item == null || item == Items.AIR) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Ítem no válido.", balanceAsLong(player)));
            return;
        }

        // Strict inventory rule:
        // 1) Must ALWAYS have at least 1 completely empty slot in main inventory (36 slots).
        // 2) Must fit the ENTIRE requested amount without dropping anything on the ground.
        ItemStack template = new ItemStack(item);
        int maxStack = Math.max(1, template.getMaxStackSize());
        int emptySlots = countEmptyMainSlots(player);
        if (emptySlots < 1) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Inventario lleno: necesitas 1 slot vacío.", balanceAsLong(player)));
            return;
        }

        int totalCapacity = computeMainInventoryCapacity(player, template, maxStack, emptySlots);
        if (rawAmount > totalCapacity) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Sin espacio suficiente para x" + rawAmount + ".", balanceAsLong(player)));
            return;
        }

        if (!isCobbleDollarsLoaded()) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "CobbleDollars no está disponible.", 0L));
            return;
        }

        long totalCost;
        try {
            totalCost = Math.multiplyExact(offer.price(), rawAmount);
        } catch (ArithmeticException ex) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "El total excede el límite.", balanceAsLong(player)));
            return;
        }

        if (!withdrawCobbleDollars(player, totalCost)) {
            ServerPlayNetworking.send(player, new ResultPayload(false, "Saldo insuficiente ($" + NUM_FMT.format(totalCost) + ").", balanceAsLong(player)));
            return;
        }

        // Deliver via silent vanilla /give and force full inventory sync to client immediately
        // (avoids desync while CrazyphoneHomeScreenMenu is the active containerMenu).
        MinecraftServer server = player.getServer();
        if (server != null) {
            String cmd = "give " + player.getScoreboardName() + " " + offer.itemId() + " " + rawAmount;
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput().withPermission(4),
                    cmd
            );
        }
        player.inventoryMenu.sendAllDataToRemote();
        player.containerMenu.broadcastChanges();

        player.level().playSound(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS,
                0.65f,
                1.15f
        );

        String displayName = template.getHoverName().getString();
        LOGGER.info("[DesgraciaBlocks] {} compró {}x {} por ${}", player.getScoreboardName(), rawAmount, offer.itemId(), totalCost);
        ServerPlayNetworking.send(
                player,
                new ResultPayload(true, "Comprado: " + rawAmount + "x " + displayName, balanceAsLong(player))
        );
    }

    private static boolean hasCrazyPhone(ServerPlayer player) {
        if (player.getMainHandItem().getItem() instanceof CrazyPhoneItem) {
            return true;
        }
        if (player.getOffhandItem().getItem() instanceof CrazyPhoneItem) {
            return true;
        }
        for (int i = 0; i < Math.min(MAIN_INVENTORY_SIZE, player.getInventory().items.size()); i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (!stack.isEmpty() && stack.getItem() instanceof CrazyPhoneItem) {
                return true;
            }
        }
        return false;
    }

    private static int countEmptyMainSlots(ServerPlayer player) {
        int empty = 0;
        int limit = Math.min(MAIN_INVENTORY_SIZE, player.getInventory().items.size());
        for (int i = 0; i < limit; i++) {
            if (player.getInventory().items.get(i).isEmpty()) {
                empty++;
            }
        }
        return empty;
    }

    private static int computeMainInventoryCapacity(ServerPlayer player, ItemStack template, int maxStack, int emptySlots) {
        long capacity = (long) emptySlots * maxStack;
        int limit = Math.min(MAIN_INVENTORY_SIZE, player.getInventory().items.size());
        for (int i = 0; i < limit; i++) {
            ItemStack slot = player.getInventory().items.get(i);
            if (!slot.isEmpty() && slot.getCount() < maxStack && ItemStack.isSameItemSameComponents(slot, template)) {
                capacity += (maxStack - slot.getCount());
            }
        }
        return capacity > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) capacity;
    }

    // ---- CobbleDollars reflection bridge ----

    private static boolean isCobbleDollarsLoaded() {
        return FabricLoader.getInstance().isModLoaded("cobbledollars");
    }

    private static long balanceAsLong(ServerPlayer player) {
        BigInteger bal = getCobbleDollarsBalance(player);
        BigInteger max = BigInteger.valueOf(Long.MAX_VALUE);
        return bal.compareTo(max) > 0 ? Long.MAX_VALUE : Math.max(0L, bal.longValue());
    }

    private static BigInteger getCobbleDollarsBalance(ServerPlayer player) {
        if (!isCobbleDollarsLoaded()) {
            return BigInteger.ZERO;
        }
        try {
            Class<?> api = Class.forName(COBBLEDOLLARS_API);
            Method getMethod = api.getMethod("getCobbleDollars", Player.class);
            Object res = getMethod.invoke(null, player);
            return res instanceof BigInteger bi ? bi : BigInteger.ZERO;
        } catch (Throwable t) {
            LOGGER.warn("DesgraciaBlocks: no se pudo leer el saldo CobbleDollars de {}: {}", player.getScoreboardName(), t.getMessage());
            return BigInteger.ZERO;
        }
    }

    private static boolean withdrawCobbleDollars(ServerPlayer player, long amount) {
        if (amount <= 0L) {
            return true;
        }
        if (!isCobbleDollarsLoaded()) {
            return false;
        }
        try {
            Class<?> api = Class.forName(COBBLEDOLLARS_API);
            Method getMethod = api.getMethod("getCobbleDollars", Player.class);
            Method setMethod = api.getMethod("setCobbleDollars", Player.class, BigInteger.class);
            Method updateMethod = null;
            try {
                updateMethod = api.getMethod("updateCobbleDollarsAccount", ServerPlayer.class);
            } catch (NoSuchMethodException ignored) {
                // Older/newer CobbleDollars builds may not expose this helper
            }

            Object res = getMethod.invoke(null, player);
            BigInteger current = res instanceof BigInteger bi ? bi : BigInteger.ZERO;
            BigInteger cost = BigInteger.valueOf(amount);
            if (current.compareTo(cost) < 0) {
                return false;
            }
            BigInteger updated = current.subtract(cost);
            setMethod.invoke(null, player, updated);
            if (updateMethod != null) {
                updateMethod.invoke(null, player);
            }
            return true;
        } catch (Throwable t) {
            LOGGER.error("DesgraciaBlocks: error descontando ${} CobbleDollars a {}", amount, player.getScoreboardName(), t);
            return false;
        }
    }
}
*///?}
