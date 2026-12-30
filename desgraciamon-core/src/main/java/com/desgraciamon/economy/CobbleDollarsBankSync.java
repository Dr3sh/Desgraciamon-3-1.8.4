package com.desgraciamon.economy;

import fr.harmex.cobbledollars.common.CobbleDollars;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CobbleDollarsBankSync {
    private static final Logger LOGGER = LoggerFactory.getLogger("desgraciamon4-economy");

    public static void syncPrices() {
        if (!CobbleDollarsBridge.INSTANCE.isAvailable()) return;
        try {
            Object bankConfig = CobbleDollars.INSTANCE.getClass().getMethod("getBankConfig").invoke(CobbleDollars.INSTANCE);
            if (bankConfig == null) return;
            Object bankRef = bankConfig.getClass().getMethod("getBank").invoke(bankConfig);
            if (bankRef == null) return;

            if (bankRef instanceof Iterable<?> legacyIterable) {
                syncLegacyBank(legacyIterable);
            } else {
                syncBeta6Bank(bankConfig, bankRef);
            }
        } catch (Throwable t) {
            LOGGER.warn("No se pudieron sincronizar los precios con CobbleDollars Bank: " + t.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static void syncBeta6Bank(Object bankConfig, Object bankRef) throws Throwable {
        Object bankObj = bankRef.getClass().getMethod("getBank").invoke(bankRef);
        if (bankObj == null) return;

        Class<?> bankClass = Class.forName("fr.harmex.cobbledollars.common.api.bank.Bank");
        Class<?> offerClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Offer");
        Class<?> inlineClass = Class.forName("fr.harmex.cobbledollars.common.world.item.trading.CobbleDollarsShopHolder$BankRef$Inline");

        Method getOffersMethod = bankObj.getClass().getMethod("getOffers");
        Map<?, ?> currentOffers = (Map<?, ?>) getOffersMethod.invoke(bankObj);

        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        MethodHandle getItemsHandle = lookup.findVirtual(offerClass, "getItems", MethodType.methodType(List.class));
        MethodHandle getPriceHandle = lookup.findVirtual(offerClass, "getPrice", MethodType.methodType(BigInteger.class));
        MethodHandle editPriceHandle = lookup.findVirtual(offerClass, "editPrice", MethodType.methodType(offerClass, BigInteger.class));
        MethodHandle offerCtorHandle = lookup.findConstructor(offerClass, MethodType.methodType(void.class, ItemStack.class, BigInteger.class, int.class));

        Set<String> presentIds = new HashSet<>();
        Map<Object, Object> updatedOffers = new LinkedHashMap<>();

        if (currentOffers != null) {
            for (Map.Entry<?, ?> entry : currentOffers.entrySet()) {
                Object offer = entry.getKey();
                if (offer == null) continue;

                List<ItemStack> stacks = (List<ItemStack>) getItemsHandle.invoke(offer);
                Object finalOffer = offer;
                if (stacks != null) {
                    for (ItemStack stack : stacks) {
                        if (stack == null || stack.isEmpty()) continue;
                        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                        presentIds.add(itemId);

                        ItemMarketConfig config = MarketEngine.INSTANCE.getItemConfig(itemId);
                        if (config != null) {
                            BigInteger newPrice = computeDynamicPrice(itemId, config);
                            BigInteger oldPrice = (BigInteger) getPriceHandle.invoke(offer);
                            if (!newPrice.equals(oldPrice)) {
                                finalOffer = editPriceHandle.invoke(offer, newPrice);
                            }
                            break;
                        }
                    }
                }
                updatedOffers.put(finalOffer, entry.getValue());
            }
        }

        // Registrar todas las megapiedras (y la megapiedra vacía) en el Banco de CobbleDollars
        for (String itemId : MarketStore.INSTANCE.getConfig().getItems().keySet()) {
            if (!MarketStore.INSTANCE.isMegastoneItemId(itemId) || presentIds.contains(itemId)) {
                continue;
            }
            ResourceLocation rl = ResourceLocation.tryParse(itemId);
            if (rl == null) continue;
            Item item = BuiltInRegistries.ITEM.get(rl);
            if (item == Items.AIR) continue;
            ItemMarketConfig config = MarketEngine.INSTANCE.getItemConfig(itemId);
            if (config == null) continue;

            BigInteger price = computeDynamicPrice(itemId, config);
            Object newOffer = offerCtorHandle.invoke(new ItemStack(item), price, -1);
            updatedOffers.put(newOffer, Collections.emptyList());
            presentIds.add(itemId);
        }

        Object newBank = bankClass.getConstructor(Map.class).newInstance(updatedOffers);
        Object newInline = inlineClass.getConstructor(bankClass).newInstance(newBank);
        bankConfig.getClass().getMethod("setBank", inlineClass).invoke(bankConfig, newInline);
    }

    @SuppressWarnings("unchecked")
    private static void syncLegacyBank(Iterable<?> legacyBank) throws Exception {
        Set<String> presentIds = new HashSet<>();
        Class<?> offerClass = null;

        for (Object offer : legacyBank) {
            if (offer == null) continue;
            if (offerClass == null) offerClass = offer.getClass();
            ItemStack stack = (ItemStack) offer.getClass().getMethod("getItem").invoke(offer);
            if (stack == null || stack.isEmpty()) continue;

            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            presentIds.add(itemId);

            ItemMarketConfig config = MarketEngine.INSTANCE.getItemConfig(itemId);
            if (config == null) continue;

            BigInteger newPrice = computeDynamicPrice(itemId, config);
            BigInteger oldPrice = (BigInteger) offer.getClass().getMethod("getPrice").invoke(offer);
            if (!newPrice.equals(oldPrice)) {
                offer.getClass().getMethod("setPrice", BigInteger.class).invoke(offer, newPrice);
            }
        }

        if (legacyBank instanceof Collection<?>) {
            Class<?> legacyOfferClass = offerClass != null
                ? offerClass
                : Class.forName("fr.harmex.cobbledollars.common.world.item.trading.shop.Offer");
            Constructor<?> offerCtor = legacyOfferClass.getConstructor(ItemStack.class, BigInteger.class, int.class);
            Method addMethod = legacyBank.getClass().getMethod("add", Object.class);
            for (String itemId : MarketStore.INSTANCE.getConfig().getItems().keySet()) {
                if (!MarketStore.INSTANCE.isMegastoneItemId(itemId) || presentIds.contains(itemId)) {
                    continue;
                }
                ResourceLocation rl = ResourceLocation.tryParse(itemId);
                if (rl == null) continue;
                Item item = BuiltInRegistries.ITEM.get(rl);
                if (item == Items.AIR) continue;
                ItemMarketConfig config = MarketEngine.INSTANCE.getItemConfig(itemId);
                if (config == null) continue;

                BigInteger price = computeDynamicPrice(itemId, config);
                addMethod.invoke(legacyBank, offerCtor.newInstance(new ItemStack(item), price, -1));
                presentIds.add(itemId);
            }
        }
    }

    private static BigInteger computeDynamicPrice(String itemId, ItemMarketConfig config) {
        double supply = MarketEngine.INSTANCE.getSupply(itemId);
        boolean isTrending = MarketEngine.INSTANCE.isTrending(itemId);
        double dynamicPrice = MarketEngine.INSTANCE.calculateUnitPrice(config, supply, isTrending);
        return BigInteger.valueOf(Math.max(1L, (long) dynamicPrice));
    }
}
