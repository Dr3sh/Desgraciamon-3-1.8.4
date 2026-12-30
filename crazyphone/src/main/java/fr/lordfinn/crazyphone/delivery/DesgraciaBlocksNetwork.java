package fr.lordfinn.crazyphone.delivery;

//? if fabric && >=1.20.5 {
/*import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

// Common & server-safe networking payloads for the DesgraciaBlocks app inside CrazyPhone.
// MUST NOT import or reference any net.minecraft.client.* or ClientPlayNetworking classes,
// because it is loaded on dedicated servers during CrazyphoneFabric#onInitialize().
public final class DesgraciaBlocksNetwork {
    private static final String NAMESPACE = "crazyphone";

    private DesgraciaBlocksNetwork() {
    }

    public record OfferDto(String itemId, long price) {
    }

    public record CategoryDto(String name, List<OfferDto> offers) {
    }

    public static final class RequestPayload implements CustomPacketPayload {
        public static final RequestPayload INSTANCE = new RequestPayload();
        public static final Type<RequestPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "desgraciablocks_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPayload> CODEC =
                StreamCodec.unit(INSTANCE);

        private RequestPayload() {
        }

        @Override
        public Type<RequestPayload> type() {
            return TYPE;
        }
    }

    public record CatalogPayload(String vendorName, long balance, List<CategoryDto> categories)
            implements CustomPacketPayload {
        public static final Type<CatalogPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "desgraciablocks_catalog"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogPayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.vendorName());
                    buf.writeVarLong(payload.balance());
                    buf.writeVarInt(payload.categories().size());
                    for (CategoryDto cat : payload.categories()) {
                        buf.writeUtf(cat.name());
                        buf.writeVarInt(cat.offers().size());
                        for (OfferDto offer : cat.offers()) {
                            buf.writeUtf(offer.itemId());
                            buf.writeVarLong(offer.price());
                        }
                    }
                },
                buf -> {
                    String vendorName = buf.readUtf();
                    long balance = buf.readVarLong();
                    int catCount = Math.max(0, Math.min(256, buf.readVarInt()));
                    List<CategoryDto> cats = new ArrayList<>(catCount);
                    for (int i = 0; i < catCount; i++) {
                        String catName = buf.readUtf();
                        int offerCount = Math.max(0, Math.min(2048, buf.readVarInt()));
                        List<OfferDto> offers = new ArrayList<>(offerCount);
                        for (int j = 0; j < offerCount; j++) {
                            offers.add(new OfferDto(buf.readUtf(), buf.readVarLong()));
                        }
                        cats.add(new CategoryDto(catName, offers));
                    }
                    return new CatalogPayload(vendorName, balance, cats);
                }
        );

        @Override
        public Type<CatalogPayload> type() {
            return TYPE;
        }
    }

    public record BuyPayload(String itemId, int amount) implements CustomPacketPayload {
        public static final Type<BuyPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "desgraciablocks_buy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BuyPayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.itemId());
                    buf.writeVarInt(payload.amount());
                },
                buf -> new BuyPayload(buf.readUtf(), buf.readVarInt())
        );

        @Override
        public Type<BuyPayload> type() {
            return TYPE;
        }
    }

    public record ResultPayload(boolean success, String message, long balance) implements CustomPacketPayload {
        public static final Type<ResultPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "desgraciablocks_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ResultPayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeBoolean(payload.success());
                    buf.writeUtf(payload.message());
                    buf.writeVarLong(payload.balance());
                },
                buf -> new ResultPayload(buf.readBoolean(), buf.readUtf(), buf.readVarLong())
        );

        @Override
        public Type<ResultPayload> type() {
            return TYPE;
        }
    }

    public static void registerCommon() {
        PayloadTypeRegistry.playC2S().register(RequestPayload.TYPE, RequestPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(CatalogPayload.TYPE, CatalogPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(BuyPayload.TYPE, BuyPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ResultPayload.TYPE, ResultPayload.CODEC);
    }

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(RequestPayload.TYPE, (payload, context) -> {
            var player = context.player();
            context.server().execute(() -> DesgraciaBlocksServer.sendCatalog(player));
        });

        ServerPlayNetworking.registerGlobalReceiver(BuyPayload.TYPE, (payload, context) -> {
            var player = context.player();
            String itemId = payload.itemId();
            int amount = payload.amount();
            context.server().execute(() -> DesgraciaBlocksServer.handleBuy(player, itemId, amount));
        });
    }
}
*///?}
