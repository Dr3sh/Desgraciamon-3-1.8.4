package com.desgraciamon.economy

import fr.harmex.cobbledollars.common.world.entity.CobbleMerchant
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.crafting.Ingredient
import org.slf4j.LoggerFactory

object CobbleMerchantCandySanitizer {
    private val logger = LoggerFactory.getLogger("desgraciamon4-economy")

    private val BLOCKED_CANDY_IDS = setOf(
        "cobblemon:exp_candy_xs",
        "cobblemon:exp_candy_s",
        "cobblemon:exp_candy_m",
        "cobblemon:exp_candy_l",
        "cobblemon:exp_candy_xl",
        "cobblemon:rare_candy"
    )

    fun register() {
        ServerEntityEvents.ENTITY_LOAD.register { entity, _ ->
            sanitizeIfMerchant(entity)
        }
        UseEntityCallback.EVENT.register { _, world, _, entity, _ ->
            if (!world.isClientSide) {
                sanitizeIfMerchant(entity)
            }
            InteractionResult.PASS
        }
    }

    fun sanitizeIfMerchant(entity: Entity) {
        if (entity !is CobbleMerchant) return
        try {
            val inlineClass = Class.forName(
                "fr.harmex.cobbledollars.common.world.item.trading.CobbleDollarsShopHolder\$ShopRef\$Inline"
            )
            val shopRefInterface = Class.forName(
                "fr.harmex.cobbledollars.common.world.item.trading.CobbleDollarsShopHolder\$ShopRef"
            )
            val shopClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Shop")
            val categoryClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Category")
            val offerClass = Class.forName("fr.harmex.cobbledollars.common.api.shop.Offer")

            val getShopRefMethod = entity.javaClass.getMethod("getShopRef")
            val shopRef = getShopRefMethod.invoke(entity) ?: return
            if (!inlineClass.isInstance(shopRef)) return

            val getShopMethod = inlineClass.getMethod("getShop")
            val shopObj = getShopMethod.invoke(shopRef) ?: return

            val getCategoriesMethod = shopClass.getMethod("getCategories")
            val categories = getCategoriesMethod.invoke(shopObj) as? List<*> ?: return

            val getNameMethod = categoryClass.getMethod("getName")
            val getOffersMethod = categoryClass.getMethod("getOffers")
            // Use getDeclaredField("ingredient") instead of getMethod("getItems") because Offer
            // has a client-only renderTooltip(..., Minecraft, GuiGraphics, ...) method that causes
            // Class.getMethod() to fail with NoClassDefFoundError on dedicated servers.
            val ingredientField = offerClass.getDeclaredField("ingredient").apply { isAccessible = true }
            val categoryCtor = categoryClass.getConstructor(String::class.java, List::class.java)
            val shopCtor = shopClass.getConstructor(List::class.java)
            val inlineCtor = inlineClass.getConstructor(shopClass)
            val setShopRefMethod = entity.javaClass.getMethod("setShopRef", shopRefInterface)

            var modified = false
            var removedCount = 0
            val newCategories = ArrayList<Any>(categories.size)

            for (catObj in categories) {
                if (catObj == null) continue
                val catName = getNameMethod.invoke(catObj) as? String ?: continue
                val offers = getOffersMethod.invoke(catObj) as? List<*> ?: continue

                val keptOffers = ArrayList<Any>(offers.size)
                for (offerObj in offers) {
                    if (offerObj == null) continue
                    val ingredient = ingredientField.get(offerObj) as? Ingredient
                    val stacks = ingredient?.items ?: emptyArray()
                    var isBlocked = false
                    for (stack in stacks) {
                        if (!stack.isEmpty) {
                            val itemId = BuiltInRegistries.ITEM.getKey(stack.item).toString()
                            if (itemId in BLOCKED_CANDY_IDS) {
                                isBlocked = true
                                break
                            }
                        }
                    }
                    if (isBlocked) {
                        modified = true
                        removedCount++
                    } else {
                        keptOffers.add(offerObj)
                    }
                }

                if (keptOffers.isNotEmpty()) {
                    newCategories.add(categoryCtor.newInstance(catName, keptOffers))
                }
            }

            if (!modified) return

            val newShop = shopCtor.newInstance(newCategories)
            val newShopRef = inlineCtor.newInstance(newShop)
            setShopRefMethod.invoke(entity, newShopRef)

            val merchantName = entity.customName?.string ?: entity.name.string
            logger.info(
                "CobbleMerchant '{}' en ({}, {}, {}): eliminadas {} ofertas de caramelos de XP.",
                merchantName,
                entity.blockX,
                entity.blockY,
                entity.blockZ,
                removedCount
            )
        } catch (e: Throwable) {
            logger.error("Error sanitizando caramelos de XP en CobbleMerchant ${entity.uuid}", e)
        }
    }
}
