package fr.lordfinn.crazyphone.delivery;

//? if fabric && >=1.20.5 {
/*import fr.lordfinn.crazyphone.Crazyphone;
import fr.lordfinn.crazyphone.client.CursorEffects;
import fr.lordfinn.crazyphone.client.gui.PhoneScale;
import fr.lordfinn.crazyphone.client.gui.PhoneScreen;
import fr.lordfinn.crazyphone.client.gui.PhoneTooltips;
import fr.lordfinn.crazyphone.client.gui.components.CrazyPhoneColors;
import fr.lordfinn.crazyphone.client.gui.components.EmojiDrawer;
import fr.lordfinn.crazyphone.client.gui.components.PhoneButton;
import fr.lordfinn.crazyphone.client.gui.components.ScrollingText;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.CategoryDto;
import fr.lordfinn.crazyphone.delivery.DesgraciaBlocksNetwork.OfferDto;
import fr.lordfinn.crazyphone.network.CrazyPhoneDefaultScreenButtonMessage;
import fr.lordfinn.crazyphone.procedures.IsPhonePasswordSetProcedure;
import fr.lordfinn.crazyphone.utils.CrazyPhoneHelper;
import fr.lordfinn.crazyphone.utils.NetworkAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

// Native-styled CrazyPhone screen for DesgraciaBlocks.
// Implements PhoneScreen so PhoneScale zoom, mouse scaling, and scissor conversion adapt cleanly
// to any window resolution and GUI scale.
// Supports two remembered view modes:
//   - Lines mode (default): icon + full non-truncated block name (2 wrapped lines, line 2 scrolls if even longer) + price.
//   - Compact mode: 3-column block grid with compact price and full-name hover tooltip.
public class DesgraciaBlocksScreen extends Screen implements PhoneScreen {
    private static final ResourceLocation PHONE_BG = Crazyphone.parseId("crazyphone:textures/screens/phone-background.png");
    private static final ResourceLocation HEADER_BANNER = Crazyphone.parseId("crazyphone:textures/screens/crazyphone-header-background.png");

    private static final int PANEL_W = 122;
    private static final int PANEL_H = 195;
    private static final int MAIN_INVENTORY_SIZE = 36;
    private static final int MAX_AMOUNT_PER_ORDER = 576;

    // Live side inventory panel shown only while DesgraciaBlocks is open (to the left of the phone)
    private static final int INV_COLS = 9;
    private static final int INV_SLOT_SIZE = 14;
    private static final int INV_PAD_X = 4;
    private static final int INV_HEADER_H = 15;
    private static final int INV_HOTBAR_GAP = 3;
    private static final int INV_PANEL_W = INV_PAD_X * 2 + INV_COLS * INV_SLOT_SIZE; // 134 px
    private static final int INV_GRID_H = 4 * INV_SLOT_SIZE + INV_HOTBAR_GAP;         // 59 px
    private static final int INV_PANEL_H = INV_HEADER_H + 4 + INV_GRID_H + 6;         // 84 px
    private static final int INV_GAP = 6;
    private static final int TOTAL_W = INV_PANEL_W + INV_GAP + PANEL_W;               // 262 px

    // Inner screen bounds relative to (leftPos, topPos)
    private static final int INNER_X = 7;
    private static final int INNER_W = 108;
    private static final int STATUS_Y = 28;
    private static final int STATUS_H = 11;
    private static final int SEARCH_Y = 40;
    private static final int SEARCH_H = 12;
    private static final int BODY_Y = 54;
    private static final int BODY_BOTTOM = 174;
    private static final int BODY_H = BODY_BOTTOM - BODY_Y; // 120 px

    // Header icon slots (right to left)
    private static final int HEADER_RELOAD_X = 102;
    private static final int HEADER_VIEW_X = 88;
    private static final int HEADER_SLOT_Y = 11;
    private static final int HEADER_SLOT_SIZE = 12;

    // Compact left category sidebar (18px wide) inside the 108px screen
    private static final int SIDEBAR_X = 8;
    private static final int SIDEBAR_W = 18;
    private static final int CAT_SLOT_H = 18;
    private static final int CAT_PITCH = 19;

    // Right content area (85px wide)
    private static final int GRID_X = 28;
    private static final int GRID_CONTENT_W = 85;
    private static final int SCROLL_STEP = 12;

    // Compact 3-column grid geometry
    private static final int GRID_COLS = 3;
    private static final int CELL_W = 27;
    private static final int CELL_H = 28;
    private static final int CELL_GAP_X = 2;
    private static final int CELL_PITCH_X = CELL_W + CELL_GAP_X; // 29
    private static final int CELL_PITCH_Y = CELL_H + 2;          // 30

    // Detailed lines mode geometry (default)
    private static final int ROW_H = 28;
    private static final int ROW_PITCH_Y = 30;
    private static final float NAME_SCALE = 0.72f;
    private static final int ROW_TEXT_OFFSET_X = 21;
    private static final int ROW_TEXT_W = GRID_CONTENT_W - ROW_TEXT_OFFSET_X - 2; // 62 px (~86 scaled px)

    // Native CrazyPhone palette
    private static final int COLOR_SCREEN_BG = 0xFFF2F4F7;
    private static final int COLOR_SUBBAR_BG = 0xFF3A4456;
    private static final int COLOR_SIDEBAR_BG = 0xFFE3E8EE;
    private static final int COLOR_CARD_BG = 0xFFFFFFFF;
    private static final int COLOR_CARD_HOVER = 0xFFFFF8DC;
    private static final int COLOR_CARD_BORDER = 0xFFC5CDD6;
    private static final int COLOR_TEXT_DARK = 0xFF2B3442;
    private static final int COLOR_TEXT_MUTED = 0xFF637083;
    private static final int COLOR_PRICE = 0xFF9E5A00;
    private static final int COLOR_BALANCE = 0xFFFFD859;
    private static final int COLOR_OK = 0xFF1E8449;
    private static final int COLOR_ERR = 0xFFC0392B;
    private static final int COLOR_TOAST_OK = 0xEC1E8449;
    private static final int COLOR_TOAST_ERR = 0xECB91C1C;

    private static final int[] QUICK_AMOUNTS = new int[]{1, 16, 32, 64, 128, 256};
    private static final NumberFormat NUM_FMT = NumberFormat.getIntegerInstance(Locale.US);

    // Remembered view mode across screen reopens (false = Lines/Details default, true = Compact 3xN grid)
    private static boolean compactMode = false;

    private record CategoryTab(String id, String displayName, ItemStack icon, int count) {
    }

    private record ProductEntry(String categoryName, String itemId, long price, ItemStack stack, String displayName, String searchKey) {
    }

    private final Screen parent;
    private double phoneScale = 1.0;
    private int leftPos;
    private int topPos;
    private int invLeft;
    private int invTop;

    private ItemStack headerIcon = ItemStack.EMPTY;
    private EditBox searchBox;
    private Button buyButton;
    private ImageButton backButton;
    private ImageButton homeButton;
    private ImageButton lockButton;

    // Cached view model (rebuilt ONLY when cacheVersion, selectedCategory or searchQuery changes)
    private final List<CategoryTab> categoryTabs = new ArrayList<>();
    private final List<ProductEntry> allProducts = new ArrayList<>();
    private final List<ProductEntry> visibleProducts = new ArrayList<>();
    private int builtCacheVersion = -1;
    private String builtCategory = null;
    private String builtQuery = null;

    private String selectedCategory = "ALL";
    private int catScrollY = 0;
    private int gridScrollY = 0;
    private boolean draggingGridScroll = false;
    private boolean draggingCatScroll = false;
    private double dragOffsetY = 0.0;

    // Detail view state
    private ProductEntry selectedProduct = null;
    private int selectedAmount = 64;

    public DesgraciaBlocksScreen(Screen parent) {
        super(Component.literal("DesgraciaBlocks"));
        this.parent = parent;
    }

    @Override
    public double phoneGuiScale() {
        return phoneScale;
    }

    @Override
    protected void init() {
        // Compute & apply PhoneScale for the combined [Inventory | Phone] layout BEFORE positioning widgets
        phoneScale = PhoneScale.computeScale(TOTAL_W, Math.max(PANEL_H, PhoneScale.PHONE_HEIGHT), 0, 0);
        PhoneScale.applyVirtualSize(this, phoneScale);
        super.init();

        int groupLeft = (this.width - TOTAL_W) / 2;
        this.invLeft = groupLeft;
        this.leftPos = groupLeft + INV_PANEL_W + INV_GAP;
        this.topPos = (this.height - PANEL_H) / 2;
        this.invTop = this.topPos + (PANEL_H - INV_PANEL_H) / 2;
        if (this.headerIcon.isEmpty()) {
            this.headerIcon = new ItemStack(Items.BRICKS);
        }

        // Search bar
        String previousText = searchBox != null ? searchBox.getValue() : "";
        searchBox = new EditBox(this.font, leftPos + 8, topPos + SEARCH_Y, 106, SEARCH_H, Component.literal("Buscar"));
        searchBox.setMaxLength(48);
        searchBox.setValue(previousText);
        searchBox.setHint(Component.literal("Buscar bloque...").withStyle(ChatFormatting.GRAY));
        searchBox.setResponder(text -> {
            gridScrollY = 0;
            if (selectedProduct != null && !text.isEmpty()) {
                selectedProduct = null;
            }
            rebuildVisibleIfNeeded();
            updateWidgetVisibility();
        });
        this.addRenderableWidget(searchBox);

        // Native PhoneButton for purchasing in detail view (positioned cleanly below Total line)
        buyButton = PhoneButton.builder(PhoneButton.Style.PRIMARY, Component.literal("Comprar"), btn -> triggerDetailBuy())
                .bounds(leftPos + 11, topPos + 155, 100, 14)
                .build();
        this.addRenderableWidget(buyButton);

        // Native CrazyPhone footer buttons (exact same sprites & coordinates as CrazyPhoneDefaultScreenScreen)
        backButton = createFooterButton(
                leftPos + 14, topPos + 180,
                "crazyphone:textures/screens/crazyphone-back.png",
                "crazyphone:textures/screens/crazyphone-back-hover.png",
                "gui.crazyphone.crazyphone_home_screen.tooltip_back",
                btn -> onBackPressed()
        );
        homeButton = createFooterButton(
                leftPos + 46, topPos + 180,
                "crazyphone:textures/screens/crazyphone-home.png",
                "crazyphone:textures/screens/crazyphone-home-hover.png",
                "gui.crazyphone.crazyphone_home_screen.tooltip_home",
                btn -> onHomePressed()
        );
        lockButton = createFooterButton(
                leftPos + 78, topPos + 180,
                "crazyphone:textures/screens/crazyphone-lock.png",
                "crazyphone:textures/screens/crazyphone-lock-hover.png",
                "gui.crazyphone.crazyphone_home_screen.tooltip_lock",
                btn -> onLockPressed()
        );

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            boolean hasPassword = IsPhonePasswordSetProcedure.execute(mc.player.level(), CrazyPhoneHelper.getMainHandItemOrEmpty(mc.player));
            lockButton.active = hasPassword;
        }

        this.addRenderableWidget(backButton);
        this.addRenderableWidget(homeButton);
        this.addRenderableWidget(lockButton);

        DesgraciaBlocksClient.clearStatus();
        DesgraciaBlocksClient.onUpdate = () -> {
            if (this.minecraft != null && this.minecraft.screen == this) {
                rebuildAllIfNeeded();
                rebuildVisibleIfNeeded();
            }
        };

        builtCacheVersion = -1;
        rebuildAllIfNeeded();
        rebuildVisibleIfNeeded();
        updateWidgetVisibility();
        DesgraciaBlocksClient.requestCatalog();
    }

    private ImageButton createFooterButton(int x, int y, String normalTex, String hoverTex, String tooltipKey, Button.OnPress onPress) {
        ImageButton btn = new ImageButton(x, y, 29, 12,
                new WidgetSprites(Crazyphone.parseId(normalTex), Crazyphone.parseId(hoverTex)),
                onPress) {
            @Override
            public void renderWidget(GuiGraphics g, int mx, int my, float partialTicks) {
                ResourceLocation sprite = sprites.get(isActive(), isHoveredOrFocused());
                g.blit(sprite, getX(), getY(), 0, 0, width, height, width, height);
            }
        };
        btn.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
        return btn;
    }

    private void updateWidgetVisibility() {
        boolean detail = selectedProduct != null;
        if (searchBox != null) {
            searchBox.visible = !detail;
            searchBox.active = !detail;
        }
        if (buyButton != null) {
            buyButton.visible = detail;
            buyButton.active = detail;
        }
    }

    @Override
    public void removed() {
        DesgraciaBlocksClient.onUpdate = null;
        super.removed();
    }

    // ---- Navigation ----

    private void onBackPressed() {
        EmojiDrawer.playClick();
        if (selectedProduct != null) {
            selectedProduct = null;
            updateWidgetVisibility();
        } else {
            returnToParent();
        }
    }

    private void onHomePressed() {
        EmojiDrawer.playClick();
        returnToParent();
    }

    private void onLockPressed() {
        EmojiDrawer.playClick();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            Player player = mc.player;
            int px = player.getBlockX();
            int py = player.getBlockY();
            int pz = player.getBlockZ();
            HashMap<String, String> empty = new HashMap<>();
            NetworkAccess.sendToServer(new CrazyPhoneDefaultScreenButtonMessage(2, px, py, pz, empty));
            CrazyPhoneDefaultScreenButtonMessage.handleButtonAction(player, 2, px, py, pz, empty);
        } else {
            returnToParent();
        }
    }

    private void returnToParent() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- Cache rebuild (only when needed, never per frame) ----

    private void rebuildAllIfNeeded() {
        int currentVersion = DesgraciaBlocksClient.cacheVersion;
        if (currentVersion == builtCacheVersion) {
            return;
        }
        builtCacheVersion = currentVersion;

        categoryTabs.clear();
        allProducts.clear();

        List<CategoryDto> cats = DesgraciaBlocksClient.categories;
        int totalItems = 0;
        for (CategoryDto cat : cats) {
            ItemStack firstIcon = ItemStack.EMPTY;
            int catCount = 0;
            for (OfferDto offer : cat.offers()) {
                ResourceLocation rl = ResourceLocation.tryParse(offer.itemId());
                if (rl == null) {
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
                if (item == null || item == Items.AIR) {
                    continue;
                }
                ItemStack stack = new ItemStack(item);
                if (firstIcon.isEmpty()) {
                    firstIcon = stack;
                }
                String displayName = stack.getHoverName().getString();
                String searchKey = (displayName + " " + offer.itemId()).toLowerCase(Locale.ROOT);
                allProducts.add(new ProductEntry(cat.name(), offer.itemId(), offer.price(), stack, displayName, searchKey));
                catCount++;
                totalItems++;
            }
            if (catCount > 0) {
                categoryTabs.add(new CategoryTab(cat.name(), cat.name(), firstIcon, catCount));
            }
        }
        categoryTabs.add(0, new CategoryTab("ALL", "Todos", new ItemStack(Items.CHEST), totalItems));

        boolean catStillExists = false;
        for (CategoryTab tab : categoryTabs) {
            if (tab.id().equals(selectedCategory)) {
                catStillExists = true;
                break;
            }
        }
        if (!catStillExists) {
            selectedCategory = "ALL";
        }
        builtCategory = null;
        builtQuery = null;

        if (selectedProduct != null) {
            ProductEntry match = null;
            for (ProductEntry entry : allProducts) {
                if (entry.itemId().equals(selectedProduct.itemId())) {
                    match = entry;
                    break;
                }
            }
            selectedProduct = match;
            updateWidgetVisibility();
        }
    }

    private void rebuildVisibleIfNeeded() {
        String query = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        if (selectedCategory.equals(builtCategory) && query.equals(builtQuery)) {
            return;
        }
        builtCategory = selectedCategory;
        builtQuery = query;

        visibleProducts.clear();
        boolean all = "ALL".equals(selectedCategory);
        for (ProductEntry entry : allProducts) {
            if (!all && !entry.categoryName().equals(selectedCategory)) {
                continue;
            }
            if (!query.isEmpty() && !entry.searchKey().contains(query)) {
                continue;
            }
            visibleProducts.add(entry);
        }
        catScrollY = Mth.clamp(catScrollY, 0, maxCatScrollY());
        gridScrollY = Mth.clamp(gridScrollY, 0, maxGridScrollY());
    }

    private int maxCatScrollY() {
        int contentH = categoryTabs.size() * CAT_PITCH + 2;
        return Math.max(0, contentH - BODY_H);
    }

    private int maxGridScrollY() {
        int contentH;
        if (compactMode) {
            int rows = (visibleProducts.size() + GRID_COLS - 1) / GRID_COLS;
            contentH = rows * CELL_PITCH_Y + 2;
        } else {
            contentH = visibleProducts.size() * ROW_PITCH_Y + 2;
        }
        return Math.max(0, contentH - BODY_H);
    }

    // Prevent Minecraft 1.21's Screen#render() from calling renderBlurredBackground() over our drawn UI
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    // ---- Rendering ----

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        if (builtCacheVersion != DesgraciaBlocksClient.cacheVersion) {
            rebuildAllIfNeeded();
            rebuildVisibleIfNeeded();
        }

        // Light native dim matching CrazyPhoneDefaultScreenScreen (drawn once, zero blur)
        g.fill(0, 0, this.width, this.height, 0x50000000);

        // Phone outer frame
        g.blit(PHONE_BG, leftPos, topPos, 0, 0, PANEL_W, PANEL_H, PANEL_W, PANEL_H);

        // Inner screen backdrop
        int sx = leftPos + INNER_X;
        g.fill(sx, topPos + 26, sx + INNER_W, topPos + BODY_BOTTOM, COLOR_SCREEN_BG);

        // Native CrazyPhone yellow header banner
        g.blit(HEADER_BANNER, leftPos + 4, topPos + 9, 0, 0, 114, 18, 114, 18);
        g.pose().pushPose();
        g.pose().translate(leftPos + 8, topPos + 11, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.renderItem(headerIcon, 0, 0);
        g.pose().popPose();

        // Header right icons: view mode toggle (☰ / ⊞) + reload (↻)
        int viewSlotX = leftPos + HEADER_VIEW_X;
        int reloadSlotX = leftPos + HEADER_RELOAD_X;
        int slotY = topPos + HEADER_SLOT_Y;
        boolean viewHovered = inRect(mouseX, mouseY, viewSlotX, slotY, HEADER_SLOT_SIZE, HEADER_SLOT_SIZE);
        boolean reloadHovered = inRect(mouseX, mouseY, reloadSlotX, slotY, HEADER_SLOT_SIZE, HEADER_SLOT_SIZE);

        if (viewHovered) {
            CursorEffects.requestPointerCursor();
            drawHeaderSlotHover(g, viewSlotX, slotY);
        }
        String viewGlyph = compactMode ? "☰" : "⊞";
        g.drawString(this.font, viewGlyph, viewSlotX + (HEADER_SLOT_SIZE - this.font.width(viewGlyph)) / 2, slotY + 2, 0xFF404040, false);

        if (reloadHovered) {
            CursorEffects.requestPointerCursor();
            drawHeaderSlotHover(g, reloadSlotX, slotY);
        }
        g.drawString(this.font, "↻", reloadSlotX + 3, slotY + 2, 0xFF404040, false);

        // Title scrolls smoothly inside the remaining width before the view toggle icon
        g.pose().pushPose();
        g.pose().translate(0f, -0.5f, 0f);
        ScrollingText.render(g, this.font, Component.literal("DesgraciaBlocks"), leftPos + 23, topPos + 14, 63, 0xFF404040);
        g.pose().popPose();

        // Status sub-bar: live CobbleDollars balance & free inventory slots
        int subY = topPos + STATUS_Y;
        g.fill(sx, subY, sx + INNER_W, subY + STATUS_H, COLOR_SUBBAR_BG);
        String balText = "$" + formatCompact(DesgraciaBlocksClient.balance);
        g.drawString(this.font, balText, sx + 3, subY + 2, COLOR_BALANCE, false);

        int emptySlots = countEmptyMainSlots();
        String slotsText = emptySlots + " lib.";
        int slotsColor = emptySlots > 0 ? 0xFFB8F2CC : 0xFFFF8A80;
        g.drawString(this.font, slotsText, sx + INNER_W - this.font.width(slotsText) - 3, subY + 2, slotsColor, false);

        List<Component> tooltip = null;
        if (viewHovered) {
            tooltip = List.of(
                    Component.literal(compactMode ? "Cambiar a Líneas (Detalles)" : "Cambiar a Compacto (Casillas)")
                            .withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD),
                    Component.literal(compactMode ? "Muestra el nombre completo de cada bloque." : "Muestra cuadrícula de 3×N bloques.")
                            .withStyle(ChatFormatting.GRAY)
            );
        } else if (reloadHovered) {
            tooltip = List.of(
                    Component.literal("Sincronizar catálogo").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD),
                    Component.literal("Actualiza bloques y precios del vendedor.").withStyle(ChatFormatting.GRAY)
            );
        }

        // Live read-only player inventory panel to the left of the phone (only in DesgraciaBlocks)
        List<Component> invTip = renderSideInventory(g, mouseX, mouseY, emptySlots);
        if (tooltip == null) {
            tooltip = invTip;
        }

        if (selectedProduct != null) {
            List<Component> detailTip = renderDetailView(g, mouseX, mouseY, emptySlots);
            if (tooltip == null) {
                tooltip = detailTip;
            }
        } else {
            List<Component> catalogTip = renderCatalogView(g, mouseX, mouseY);
            if (tooltip == null) {
                tooltip = catalogTip;
            }
        }

        // Widgets (searchBox, buyButton, footer ImageButtons)
        super.render(g, mouseX, mouseY, partialTicks);

        // Status toast banner (prominent, inside phone, zero chat spam)
        renderToast(g, sx);

        if (tooltip != null) {
            g.renderComponentTooltip(this.font, PhoneTooltips.wrap(this.font, tooltip), mouseX, mouseY);
        }
    }

    private List<Component> renderSideInventory(GuiGraphics g, int mouseX, int mouseY, int emptySlots) {
        int px = invLeft;
        int py = invTop;
        boolean full = emptySlots == 0;
        int outerBorder = full ? COLOR_ERR : COLOR_SUBBAR_BG;

        // Drop shadow & native CrazyPhone-styled card frame
        g.fill(px + 2, py + 2, px + INV_PANEL_W + 2, py + INV_PANEL_H + 2, 0x48000000);
        g.fill(px, py, px + INV_PANEL_W, py + INV_PANEL_H, COLOR_SCREEN_BG);
        g.fill(px, py, px + INV_PANEL_W, py + INV_HEADER_H, full ? 0xFF8C2626 : COLOR_SUBBAR_BG);
        g.renderOutline(px, py, INV_PANEL_W, INV_PANEL_H, outerBorder);

        // Header title & live free-slots badge
        g.pose().pushPose();
        g.pose().translate(px + 4, py + 4.5f, 0);
        g.pose().scale(0.8f, 0.8f, 1f);
        g.drawString(this.font, "Tu inventario", 0, 0, 0xFFFFFFFF, false);
        g.pose().popPose();

        String badge = full ? "LLENO" : emptySlots + "/36 lib.";
        int badgeColor = full ? 0xFFFFB3B3 : 0xFFB8F2CC;
        int badgeW = (int) (this.font.width(badge) * 0.72f);
        g.pose().pushPose();
        g.pose().translate(px + INV_PANEL_W - badgeW - 4, py + 5f, 0);
        g.pose().scale(0.72f, 0.72f, 1f);
        g.drawString(this.font, badge, 0, 0, badgeColor, false);
        g.pose().popPose();

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return null;
        }

        int gridX = px + INV_PAD_X;
        int gridY = py + INV_HEADER_H + 4;
        // Subtle separator line between main 27 slots and hotbar 9 slots
        int sepY = gridY + 3 * INV_SLOT_SIZE + 1;
        g.fill(gridX, sepY, gridX + INV_COLS * INV_SLOT_SIZE, sepY + 1, 0xFFB8C2CE);

        ItemStack hoveredStack = ItemStack.EMPTY;
        var items = mc.player.getInventory().items;

        for (int row = 0; row < 4; row++) {
            int rowY = gridY + row * INV_SLOT_SIZE + (row == 3 ? INV_HOTBAR_GAP : 0);
            for (int col = 0; col < INV_COLS; col++) {
                // Standard Minecraft inventory layout: rows 0-2 = slots 9..35, row 3 = hotbar 0..8
                int invIdx = (row < 3) ? (9 + row * INV_COLS + col) : col;
                int slotX = gridX + col * INV_SLOT_SIZE;

                ItemStack stack = invIdx < items.size() ? items.get(invIdx) : ItemStack.EMPTY;
                boolean isEmpty = stack.isEmpty();
                boolean isHov = inRect(mouseX, mouseY, slotX, rowY, INV_SLOT_SIZE, INV_SLOT_SIZE);

                // Empty slots render clean white so free space stands out clearly at a glance
                int bg = isHov ? COLOR_CARD_HOVER : (isEmpty ? COLOR_CARD_BG : 0xFFDDE3EA);
                int border = isHov ? CrazyPhoneColors.ACCENT_YELLOW : (isEmpty ? 0xFFD0D8E2 : 0xFFB0BAC6);
                g.fill(slotX, rowY, slotX + INV_SLOT_SIZE, rowY + INV_SLOT_SIZE, bg);
                g.renderOutline(slotX, rowY, INV_SLOT_SIZE, INV_SLOT_SIZE, border);

                if (!isEmpty) {
                    g.pose().pushPose();
                    g.pose().translate(slotX + 1, rowY + 1, 0);
                    g.pose().scale(0.75f, 0.75f, 1f);
                    g.renderItem(stack, 0, 0);
                    g.pose().popPose();

                    if (stack.getCount() > 1) {
                        String countStr = String.valueOf(stack.getCount());
                        float cScale = 0.62f;
                        int cw = this.font.width(countStr);
                        g.pose().pushPose();
                        g.pose().translate(slotX + INV_SLOT_SIZE - 1 - cw * cScale, rowY + INV_SLOT_SIZE - 5.5f, 200f);
                        g.pose().scale(cScale, cScale, 1f);
                        g.drawString(this.font, countStr, 0, 0, 0xFFFFFFFF, true);
                        g.pose().popPose();
                    }

                    if (isHov) {
                        hoveredStack = stack;
                    }
                }
            }
        }

        if (!hoveredStack.isEmpty()) {
            return List.of(
                    hoveredStack.getHoverName().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD),
                    Component.literal("Cantidad: " + hoveredStack.getCount()).withStyle(ChatFormatting.GRAY)
            );
        }
        return null;
    }

    private void drawHeaderSlotHover(GuiGraphics g, int slotX, int slotY) {
        g.fill(slotX + 1, slotY, slotX + HEADER_SLOT_SIZE - 1, slotY + HEADER_SLOT_SIZE, 0x80FFFFFF);
        g.fill(slotX, slotY + 1, slotX + HEADER_SLOT_SIZE, slotY + HEADER_SLOT_SIZE - 1, 0x80FFFFFF);
    }

    private List<Component> renderCatalogView(GuiGraphics g, int mouseX, int mouseY) {
        int bodyTop = topPos + BODY_Y;
        int bodyBottom = topPos + BODY_BOTTOM;
        int sidebarLeft = leftPos + SIDEBAR_X;
        int gridLeft = leftPos + GRID_X;

        List<Component> hoveredTooltip = null;

        // ---- Left compact category sidebar (18px wide) ----
        g.fill(sidebarLeft - 1, bodyTop, sidebarLeft + SIDEBAR_W + 1, bodyBottom, COLOR_SIDEBAR_BG);
        g.fill(sidebarLeft + SIDEBAR_W, bodyTop, sidebarLeft + SIDEBAR_W + 1, bodyBottom, 0xFFBAC3CE);

        g.enableScissor(sidebarLeft - 1, bodyTop, sidebarLeft + SIDEBAR_W, bodyBottom);
        CategoryTab hoveredTab = null;
        for (int i = 0; i < categoryTabs.size(); i++) {
            CategoryTab tab = categoryTabs.get(i);
            int ty = bodyTop + 1 + i * CAT_PITCH - catScrollY;
            if (ty + CAT_SLOT_H < bodyTop || ty > bodyBottom) {
                continue;
            }
            boolean active = tab.id().equals(selectedCategory);
            boolean insideBounds = inRect(mouseX, mouseY, sidebarLeft, bodyTop, SIDEBAR_W, BODY_H);
            boolean isHov = insideBounds && inRect(mouseX, mouseY, sidebarLeft, ty, SIDEBAR_W, CAT_SLOT_H);

            if (active) {
                g.fill(sidebarLeft, ty, sidebarLeft + SIDEBAR_W, ty + CAT_SLOT_H, 0xFFFFF0B3);
                g.renderOutline(sidebarLeft, ty, SIDEBAR_W, CAT_SLOT_H, CrazyPhoneColors.ACCENT_YELLOW);
            } else if (isHov) {
                g.fill(sidebarLeft, ty, sidebarLeft + SIDEBAR_W, ty + CAT_SLOT_H, 0xFFFFFFFF);
                g.renderOutline(sidebarLeft, ty, SIDEBAR_W, CAT_SLOT_H, 0xFF9AA6B2);
            }

            if (!tab.icon().isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(sidebarLeft + 3, ty + 3, 0);
                g.pose().scale(0.75f, 0.75f, 1f);
                g.renderItem(tab.icon(), 0, 0);
                g.pose().popPose();
            }

            if (isHov) {
                hoveredTab = tab;
                CursorEffects.requestPointerCursor();
            }
        }
        g.disableScissor();

        // Subtle draggable scrollbar for left category sidebar when overflowing
        int maxCatScroll = maxCatScrollY();
        if (maxCatScroll > 0) {
            int barX = sidebarLeft + SIDEBAR_W - 1;
            int totalH = BODY_H + maxCatScroll;
            int thumbH = Math.max(12, (BODY_H * BODY_H) / totalH);
            int thumbY = bodyTop + (int) (((BODY_H - thumbH) * (double) catScrollY) / maxCatScroll);
            boolean hovBar = inRect(mouseX, mouseY, barX - 1, bodyTop, 4, BODY_H);
            if (hovBar || draggingCatScroll) {
                CursorEffects.requestPointerCursor();
            }
            g.fill(barX, bodyTop, barX + 2, bodyBottom, 0xFFB8C2CE);
            g.fill(barX, thumbY, barX + 2, thumbY + thumbH, (hovBar || draggingCatScroll) ? 0xFFFFD859 : CrazyPhoneColors.ACCENT_YELLOW);
        }

        if (hoveredTab != null) {
            hoveredTooltip = List.of(
                    Component.literal(hoveredTab.displayName()).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD),
                    Component.literal(hoveredTab.count() + " bloques").withStyle(ChatFormatting.GRAY)
            );
        }

        // ---- Right product list / grid ----
        if (!DesgraciaBlocksClient.loaded) {
            String msg = "Cargando...";
            g.drawString(this.font, msg, gridLeft + (GRID_CONTENT_W - this.font.width(msg)) / 2, bodyTop + 44, COLOR_TEXT_MUTED, false);
            return hoveredTooltip;
        }
        if (visibleProducts.isEmpty()) {
            String msg = "Sin bloques";
            g.drawString(this.font, msg, gridLeft + (GRID_CONTENT_W - this.font.width(msg)) / 2, bodyTop + 44, COLOR_TEXT_MUTED, false);
            return hoveredTooltip;
        }

        g.enableScissor(gridLeft, bodyTop, gridLeft + GRID_CONTENT_W, bodyBottom);
        ProductEntry hoveredProduct = null;
        boolean insideGrid = inRect(mouseX, mouseY, gridLeft, bodyTop, GRID_CONTENT_W, BODY_H);

        if (compactMode) {
            // Compact 3-column grid
            int startRow = Math.max(0, gridScrollY / CELL_PITCH_Y);
            int visibleRows = (BODY_H + CELL_PITCH_Y - 1) / CELL_PITCH_Y + 1;
            int endIndex = Math.min(visibleProducts.size(), (startRow + visibleRows) * GRID_COLS);

            for (int idx = startRow * GRID_COLS; idx < endIndex; idx++) {
                ProductEntry entry = visibleProducts.get(idx);
                int col = idx % GRID_COLS;
                int row = idx / GRID_COLS;
                int cx = gridLeft + col * CELL_PITCH_X;
                int cy = bodyTop + 1 + row * CELL_PITCH_Y - gridScrollY;
                if (cy + CELL_H < bodyTop || cy > bodyBottom) {
                    continue;
                }

                boolean isHov = insideGrid && inRect(mouseX, mouseY, cx, cy, CELL_W, CELL_H);
                g.fill(cx, cy, cx + CELL_W, cy + CELL_H, isHov ? COLOR_CARD_HOVER : COLOR_CARD_BG);
                g.renderOutline(cx, cy, CELL_W, CELL_H, isHov ? CrazyPhoneColors.ACCENT_YELLOW : COLOR_CARD_BORDER);

                g.renderItem(entry.stack(), cx + 5, cy + 2);

                String pText = "$" + formatCompact(entry.price());
                int pw = this.font.width(pText);
                if (pw > CELL_W - 2) {
                    float scale = (CELL_W - 2f) / pw;
                    g.pose().pushPose();
                    g.pose().translate(cx + CELL_W / 2f, cy + 19.5f, 0);
                    g.pose().scale(scale, scale, 1f);
                    g.drawString(this.font, pText, -pw / 2, 0, COLOR_PRICE, false);
                    g.pose().popPose();
                } else {
                    g.drawString(this.font, pText, cx + (CELL_W - pw) / 2, cy + 19, COLOR_PRICE, false);
                }

                if (isHov) {
                    hoveredProduct = entry;
                    CursorEffects.requestPointerCursor();
                }
            }
        } else {
            // Detailed lines mode (default): icon + 2-line full name (scrolling line 2 if ultra-long) + price
            int startIdx = Math.max(0, gridScrollY / ROW_PITCH_Y);
            int visibleCount = (BODY_H + ROW_PITCH_Y - 1) / ROW_PITCH_Y + 1;
            int endIdx = Math.min(visibleProducts.size(), startIdx + visibleCount);

            for (int idx = startIdx; idx < endIdx; idx++) {
                ProductEntry entry = visibleProducts.get(idx);
                int cx = gridLeft;
                int cy = bodyTop + 1 + idx * ROW_PITCH_Y - gridScrollY;
                if (cy + ROW_H < bodyTop || cy > bodyBottom) {
                    continue;
                }

                boolean isHov = insideGrid && inRect(mouseX, mouseY, cx, cy, GRID_CONTENT_W, ROW_H);
                g.fill(cx, cy, cx + GRID_CONTENT_W, cy + ROW_H, isHov ? COLOR_CARD_HOVER : COLOR_CARD_BG);
                g.renderOutline(cx, cy, GRID_CONTENT_W, ROW_H, isHov ? CrazyPhoneColors.ACCENT_YELLOW : COLOR_CARD_BORDER);

                // 16x16 real in-game block icon centered vertically on the left
                g.renderItem(entry.stack(), cx + 3, cy + 6);

                // Full block name in up to 2 wrapped lines (line 2 uses ScrollingText if even longer)
                renderTwoLineName(g, entry.displayName(), cx + ROW_TEXT_OFFSET_X, cy + 3, ROW_TEXT_W, NAME_SCALE, COLOR_TEXT_DARK);

                // Unit price line at bottom of row
                String pText = "$" + NUM_FMT.format(entry.price()) + " c/u";
                g.pose().pushPose();
                g.pose().translate(cx + ROW_TEXT_OFFSET_X, cy + 20, 0);
                g.pose().scale(0.68f, 0.68f, 1f);
                g.drawString(this.font, pText, 0, 0, COLOR_PRICE, false);
                g.pose().popPose();

                if (isHov) {
                    hoveredProduct = entry;
                    CursorEffects.requestPointerCursor();
                }
            }
        }
        g.disableScissor();

        // Subtle draggable scrollbar on the right edge of the product list/grid
        int maxScroll = maxGridScrollY();
        if (maxScroll > 0) {
            int barX = gridLeft + GRID_CONTENT_W;
            int totalH = BODY_H + maxScroll;
            int thumbH = Math.max(12, (BODY_H * BODY_H) / totalH);
            int thumbY = bodyTop + (int) (((BODY_H - thumbH) * (double) gridScrollY) / maxScroll);
            boolean hovBar = inRect(mouseX, mouseY, barX - 1, bodyTop, 4, BODY_H);
            if (hovBar || draggingGridScroll) {
                CursorEffects.requestPointerCursor();
            }
            g.fill(barX, bodyTop, barX + 2, bodyBottom, 0xFFD0D7DF);
            g.fill(barX, thumbY, barX + 2, thumbY + thumbH, (hovBar || draggingGridScroll) ? 0xFFFFD859 : CrazyPhoneColors.ACCENT_YELLOW);
        }

        if (hoveredProduct != null) {
            int quickStack = Math.min(64, Math.max(1, hoveredProduct.stack().getMaxStackSize()));
            hoveredTooltip = List.of(
                    hoveredProduct.stack().getHoverName().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD),
                    Component.literal("Sección: " + hoveredProduct.categoryName()).withStyle(ChatFormatting.GRAY),
                    Component.literal("Precio: $" + NUM_FMT.format(hoveredProduct.price()) + " c/u").withStyle(ChatFormatting.GOLD),
                    Component.literal("Clic: elegir cantidad").withStyle(ChatFormatting.AQUA),
                    Component.literal("Shift+Clic: comprar x" + quickStack).withStyle(ChatFormatting.GREEN)
            );
        }
        return hoveredTooltip;
    }

    // Draws a block name across up to 2 crisp wrapped lines at the given scale.
    // If the name still exceeds 2 lines, the remainder scrolls smoothly on line 2 via ScrollingText
    // so NO block name is ever truncated or lost.
    private void renderTwoLineName(GuiGraphics g, String fullText, int x, int y, int maxWidth, float scale, int color) {
        int scaledMaxW = Math.max(16, (int) (maxWidth / scale));
        int lineStep = 8;

        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);

        if (this.font.width(fullText) <= scaledMaxW) {
            g.drawString(this.font, fullText, 0, 2, color, false);
            g.pose().popPose();
            return;
        }

        // Split words greedily for line 1; put ALL remaining text on line 2
        String[] words = fullText.split(" ");
        StringBuilder line1 = new StringBuilder();
        int wordIdx = 0;
        while (wordIdx < words.length) {
            String candidate = line1.isEmpty() ? words[wordIdx] : line1 + " " + words[wordIdx];
            if (!line1.isEmpty() && this.font.width(candidate) > scaledMaxW) {
                break;
            }
            if (line1.isEmpty() && this.font.width(candidate) > scaledMaxW) {
                // Single very long word without spaces: hard-split at fit width
                String firstPart = this.font.plainSubstrByWidth(candidate, scaledMaxW);
                if (firstPart.isEmpty()) {
                    firstPart = candidate.substring(0, 1);
                }
                g.drawString(this.font, firstPart, 0, 0, color, false);
                String rest = candidate.substring(firstPart.length());
                for (int j = 1; j < words.length; j++) {
                    rest += " " + words[j];
                }
                ScrollingText.render(g, this.font, Component.literal(rest.trim()), 0, lineStep, scaledMaxW, color);
                g.pose().popPose();
                return;
            }
            line1.setLength(0);
            line1.append(candidate);
            wordIdx++;
        }

        g.drawString(this.font, line1.toString(), 0, 0, color, false);

        StringBuilder rest = new StringBuilder();
        for (int j = wordIdx; j < words.length; j++) {
            if (!rest.isEmpty()) {
                rest.append(' ');
            }
            rest.append(words[j]);
        }
        String line2 = rest.toString();
        if (!line2.isEmpty()) {
            if (this.font.width(line2) <= scaledMaxW) {
                g.drawString(this.font, line2, 0, lineStep, color, false);
            } else {
                ScrollingText.render(g, this.font, Component.literal(line2), 0, lineStep, scaledMaxW, color);
            }
        }
        g.pose().popPose();
    }

    private List<Component> renderDetailView(GuiGraphics g, int mouseX, int mouseY, int emptySlots) {
        ProductEntry p = selectedProduct;
        if (p == null) {
            return null;
        }

        int sx = leftPos + INNER_X;
        int top = topPos + SEARCH_Y;

        // Back-to-catalog button (topPos + 40 .. 52)
        boolean backHov = inRect(mouseX, mouseY, sx + 2, top, 52, 12);
        if (backHov) {
            CursorEffects.requestPointerCursor();
        }
        g.fill(sx + 2, top, sx + 54, top + 12, backHov ? 0xFFDDE3EA : COLOR_CARD_BG);
        g.renderOutline(sx + 2, top, 52, 12, backHov ? CrazyPhoneColors.ACCENT_YELLOW : COLOR_CARD_BORDER);
        g.drawString(this.font, "< Catálogo", sx + 5, top + 2, COLOR_TEXT_DARK, false);

        // Product card (topPos + 54 .. 96)
        int cardY = top + 14;
        g.fill(sx + 2, cardY, sx + INNER_W - 2, cardY + 42, COLOR_CARD_BG);
        g.renderOutline(sx + 2, cardY, INNER_W - 4, 42, COLOR_CARD_BORDER);

        g.pose().pushPose();
        g.pose().translate(sx + 7, cardY + 9, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.renderItem(p.stack(), 0, 0);
        g.pose().popPose();

        // Full non-truncated name on up to 2 lines (line 2 scrolls if ultra-long)
        renderTwoLineName(g, p.displayName(), sx + 35, cardY + 4, 68, 0.78f, COLOR_TEXT_DARK);
        ScrollingText.render(g, this.font, Component.literal(p.categoryName()), sx + 35, cardY + 20, 68, COLOR_TEXT_MUTED);
        g.drawString(this.font, "$" + NUM_FMT.format(p.price()) + " c/u", sx + 35, cardY + 30, COLOR_PRICE, false);

        // Quantity selector row (topPos + 99 .. 112)
        int qy = top + 59;
        g.drawString(this.font, "Cant.", sx + 3, qy + 3, COLOR_TEXT_DARK, false);
        drawMiniBtn(g, sx + 38, qy, 16, 13, "-", mouseX, mouseY, false);
        g.fill(sx + 56, qy, sx + 86, qy + 13, COLOR_CARD_BG);
        g.renderOutline(sx + 56, qy, 30, 13, COLOR_CARD_BORDER);
        String qtyStr = String.valueOf(selectedAmount);
        g.drawString(this.font, qtyStr, sx + 56 + (30 - this.font.width(qtyStr)) / 2, qy + 3, COLOR_TEXT_DARK, false);
        drawMiniBtn(g, sx + 88, qy, 16, 13, "+", mouseX, mouseY, false);

        // Quick preset buttons (2 rows x 3 cols: topPos + 115 .. 141)
        int py = qy + 16;
        for (int i = 0; i < QUICK_AMOUNTS.length; i++) {
            int amt = QUICK_AMOUNTS[i];
            int col = i % 3;
            int row = i / 3;
            int bx = sx + 3 + col * 34;
            int by = py + row * 14;
            drawMiniBtn(g, bx, by, 32, 12, "x" + amt, mouseX, mouseY, selectedAmount == amt);
        }

        // Live affordability + inventory check (topPos + 144 .. 152, clear gap above buyButton at 155)
        long total = safeMultiply(p.price(), selectedAmount);
        boolean canAfford = total >= 0 && DesgraciaBlocksClient.balance >= total;
        int capacity = computeMainInventoryCapacity(p.stack(), emptySlots);
        boolean hasSpace = emptySlots >= 1 && selectedAmount <= capacity;

        int ty = top + 104;
        String totalStr = "Total: $" + (total >= 0 ? NUM_FMT.format(total) : "MAX");
        int totalColor = (canAfford && hasSpace) ? COLOR_OK : COLOR_ERR;
        g.drawString(this.font, totalStr, sx + (INNER_W - this.font.width(totalStr)) / 2, ty, totalColor, false);

        if (buyButton != null) {
            if (!hasSpace) {
                buyButton.setMessage(Component.literal(emptySlots < 1 ? "Inv. lleno" : "Sin espacio"));
            } else if (!canAfford) {
                buyButton.setMessage(Component.literal("Saldo insuf."));
            } else {
                buyButton.setMessage(Component.literal("Comprar"));
            }
            buyButton.active = true;
        }
        return null;
    }

    private void drawMiniBtn(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my, boolean selected) {
        boolean hov = inRect(mx, my, x, y, w, h);
        if (hov) {
            CursorEffects.requestPointerCursor();
        }
        int bg = selected ? 0xFFFFF0B3 : (hov ? 0xFFFFFFFF : 0xFFE3E8EE);
        int border = selected ? CrazyPhoneColors.ACCENT_YELLOW : (hov ? 0xFF7D8A99 : COLOR_CARD_BORDER);
        g.fill(x, y, x + w, y + h, bg);
        g.renderOutline(x, y, w, h, border);
        g.drawString(this.font, label, x + (w - this.font.width(label)) / 2, y + (h - 7) / 2, COLOR_TEXT_DARK, false);
    }

    private void renderToast(GuiGraphics g, int sx) {
        String msg = DesgraciaBlocksClient.lastMessage;
        if (msg == null || msg.isEmpty()) {
            return;
        }
        if (System.currentTimeMillis() - DesgraciaBlocksClient.lastMessageTimeMs > 3500L) {
            return;
        }
        int bg = DesgraciaBlocksClient.lastSuccess ? COLOR_TOAST_OK : COLOR_TOAST_ERR;
        int ty = topPos + BODY_BOTTOM - 16;

        // Render above 3D block icons (z=150) while staying underneath tooltips (z=400)
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 300f);
        g.fill(sx + 2, ty, sx + INNER_W - 2, ty + 14, bg);
        g.renderOutline(sx + 2, ty, INNER_W - 4, 14, 0x60FFFFFF);

        int maxW = INNER_W - 10;
        String trimmed = msg;
        if (this.font.width(trimmed) > maxW) {
            while (trimmed.length() > 3 && this.font.width(trimmed + "..") > maxW) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            trimmed = trimmed + "..";
        }
        g.drawString(this.font, trimmed, sx + (INNER_W - this.font.width(trimmed)) / 2, ty + 3, 0xFFFFFFFF, false);
        g.pose().popPose();
    }

    // ---- Purchase actions & strict local pre-checks ----

    private void triggerDetailBuy() {
        ProductEntry p = selectedProduct;
        if (p == null) {
            return;
        }
        EmojiDrawer.playClick();
        attemptBuy(p, selectedAmount);
    }

    private void attemptBuy(ProductEntry p, int amount) {
        int emptySlots = countEmptyMainSlots();
        if (emptySlots < 1) {
            DesgraciaBlocksClient.showLocalStatus(false, "Inv. lleno: 1 slot vacío.");
            return;
        }
        int capacity = computeMainInventoryCapacity(p.stack(), emptySlots);
        if (amount > capacity) {
            DesgraciaBlocksClient.showLocalStatus(false, "Sin espacio para x" + amount + ".");
            return;
        }
        long total = safeMultiply(p.price(), amount);
        if (total < 0 || DesgraciaBlocksClient.balance < total) {
            DesgraciaBlocksClient.showLocalStatus(false, "Saldo insuficiente.");
            return;
        }
        DesgraciaBlocksClient.buy(p.itemId(), amount);
    }

    private int countEmptyMainSlots() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return 0;
        }
        int empty = 0;
        int limit = Math.min(MAIN_INVENTORY_SIZE, mc.player.getInventory().items.size());
        for (int i = 0; i < limit; i++) {
            if (mc.player.getInventory().items.get(i).isEmpty()) {
                empty++;
            }
        }
        return empty;
    }

    private int computeMainInventoryCapacity(ItemStack template, int emptySlots) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return 0;
        }
        int maxStack = Math.max(1, template.getMaxStackSize());
        long capacity = (long) emptySlots * maxStack;
        int limit = Math.min(MAIN_INVENTORY_SIZE, mc.player.getInventory().items.size());
        for (int i = 0; i < limit; i++) {
            ItemStack slot = mc.player.getInventory().items.get(i);
            if (!slot.isEmpty() && slot.getCount() < maxStack && ItemStack.isSameItemSameComponents(slot, template)) {
                capacity += (maxStack - slot.getCount());
            }
        }
        return capacity > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) capacity;
    }

    // ---- Input handling ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int slotY = topPos + HEADER_SLOT_Y;
        // Toggle view mode (Lines vs Compact 3xN)
        if (inRect(mouseX, mouseY, leftPos + HEADER_VIEW_X, slotY, HEADER_SLOT_SIZE, HEADER_SLOT_SIZE)) {
            EmojiDrawer.playClick();
            compactMode = !compactMode;
            gridScrollY = 0;
            return true;
        }

        // Reload icon in header
        if (inRect(mouseX, mouseY, leftPos + HEADER_RELOAD_X, slotY, HEADER_SLOT_SIZE, HEADER_SLOT_SIZE)) {
            EmojiDrawer.playClick();
            DesgraciaBlocksClient.requestCatalog();
            return true;
        }

        // Let active widgets (searchBox, buyButton, footer ImageButtons) handle clicks first
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        if (selectedProduct != null) {
            return handleDetailClick(mouseX, mouseY);
        }

        int bodyTop = topPos + BODY_Y;
        int sidebarLeft = leftPos + SIDEBAR_X;
        int gridLeft = leftPos + GRID_X;

        // Main product list/grid scrollbar click-and-drag (generous 4px hit strip)
        int maxGridScroll = maxGridScrollY();
        if (maxGridScroll > 0) {
            int barX = gridLeft + GRID_CONTENT_W;
            if (inRect(mouseX, mouseY, barX - 1, bodyTop, 4, BODY_H)) {
                int thumbH = Math.max(12, (BODY_H * BODY_H) / (BODY_H + maxGridScroll));
                int thumbY = bodyTop + (int) (((BODY_H - thumbH) * (double) gridScrollY) / maxGridScroll);
                draggingGridScroll = true;
                draggingCatScroll = false;
                if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
                    dragOffsetY = mouseY - thumbY;
                } else {
                    dragOffsetY = thumbH / 2.0;
                    double frac = Mth.clamp((mouseY - bodyTop - dragOffsetY) / Math.max(1, BODY_H - thumbH), 0.0, 1.0);
                    gridScrollY = (int) Math.round(frac * maxGridScroll);
                }
                return true;
            }
        }

        // Category sidebar scrollbar click-and-drag (generous 4px hit strip)
        int maxCatScroll = maxCatScrollY();
        if (maxCatScroll > 0) {
            int barX = sidebarLeft + SIDEBAR_W - 1;
            if (inRect(mouseX, mouseY, barX - 1, bodyTop, 4, BODY_H)) {
                int thumbH = Math.max(12, (BODY_H * BODY_H) / (BODY_H + maxCatScroll));
                int thumbY = bodyTop + (int) (((BODY_H - thumbH) * (double) catScrollY) / maxCatScroll);
                draggingCatScroll = true;
                draggingGridScroll = false;
                if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
                    dragOffsetY = mouseY - thumbY;
                } else {
                    dragOffsetY = thumbH / 2.0;
                    double frac = Mth.clamp((mouseY - bodyTop - dragOffsetY) / Math.max(1, BODY_H - thumbH), 0.0, 1.0);
                    catScrollY = (int) Math.round(frac * maxCatScroll);
                }
                return true;
            }
        }

        // Category sidebar clicks
        if (inRect(mouseX, mouseY, sidebarLeft, bodyTop, SIDEBAR_W, BODY_H)) {
            for (int i = 0; i < categoryTabs.size(); i++) {
                int ty = bodyTop + 1 + i * CAT_PITCH - catScrollY;
                if (inRect(mouseX, mouseY, sidebarLeft, ty, SIDEBAR_W, CAT_SLOT_H)) {
                    EmojiDrawer.playClick();
                    selectedCategory = categoryTabs.get(i).id();
                    gridScrollY = 0;
                    rebuildVisibleIfNeeded();
                    return true;
                }
            }
        }

        // Product list / grid clicks (normal = detail view, Shift+click = quick buy 1 stack)
        if (inRect(mouseX, mouseY, gridLeft, bodyTop, GRID_CONTENT_W, BODY_H)) {
            ProductEntry clicked = null;
            if (compactMode) {
                int startRow = Math.max(0, gridScrollY / CELL_PITCH_Y);
                int visibleRows = (BODY_H + CELL_PITCH_Y - 1) / CELL_PITCH_Y + 1;
                int endIndex = Math.min(visibleProducts.size(), (startRow + visibleRows) * GRID_COLS);
                for (int idx = startRow * GRID_COLS; idx < endIndex; idx++) {
                    int col = idx % GRID_COLS;
                    int row = idx / GRID_COLS;
                    int cx = gridLeft + col * CELL_PITCH_X;
                    int cy = bodyTop + 1 + row * CELL_PITCH_Y - gridScrollY;
                    if (inRect(mouseX, mouseY, cx, cy, CELL_W, CELL_H)) {
                        clicked = visibleProducts.get(idx);
                        break;
                    }
                }
            } else {
                int startIdx = Math.max(0, gridScrollY / ROW_PITCH_Y);
                int visibleCount = (BODY_H + ROW_PITCH_Y - 1) / ROW_PITCH_Y + 1;
                int endIdx = Math.min(visibleProducts.size(), startIdx + visibleCount);
                for (int idx = startIdx; idx < endIdx; idx++) {
                    int cy = bodyTop + 1 + idx * ROW_PITCH_Y - gridScrollY;
                    if (inRect(mouseX, mouseY, gridLeft, cy, GRID_CONTENT_W, ROW_H)) {
                        clicked = visibleProducts.get(idx);
                        break;
                    }
                }
            }

            if (clicked != null) {
                if (Screen.hasShiftDown()) {
                    int quickStack = Math.min(64, Math.max(1, clicked.stack().getMaxStackSize()));
                    attemptBuy(clicked, quickStack);
                } else {
                    EmojiDrawer.playClick();
                    selectedProduct = clicked;
                    selectedAmount = Math.min(64, Math.max(1, clicked.stack().getMaxStackSize()));
                    updateWidgetVisibility();
                }
                return true;
            }
        }

        return false;
    }

    private boolean handleDetailClick(double mx, double my) {
        int sx = leftPos + INNER_X;
        int top = topPos + SEARCH_Y;

        if (inRect(mx, my, sx + 2, top, 52, 12)) {
            onBackPressed();
            return true;
        }

        int qy = top + 59;
        if (inRect(mx, my, sx + 38, qy, 16, 13)) {
            EmojiDrawer.playClick();
            selectedAmount = Math.max(1, selectedAmount - 1);
            return true;
        }
        if (inRect(mx, my, sx + 88, qy, 16, 13)) {
            EmojiDrawer.playClick();
            selectedAmount = Math.min(MAX_AMOUNT_PER_ORDER, selectedAmount + 1);
            return true;
        }

        int py = qy + 16;
        for (int i = 0; i < QUICK_AMOUNTS.length; i++) {
            int col = i % 3;
            int row = i / 3;
            int bx = sx + 3 + col * 34;
            int by = py + row * 14;
            if (inRect(mx, my, bx, by, 32, 12)) {
                EmojiDrawer.playClick();
                selectedAmount = QUICK_AMOUNTS[i];
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && selectedProduct == null) {
            int bodyTop = topPos + BODY_Y;
            if (draggingGridScroll) {
                int maxScroll = maxGridScrollY();
                if (maxScroll > 0) {
                    int thumbH = Math.max(12, (BODY_H * BODY_H) / (BODY_H + maxScroll));
                    double frac = Mth.clamp((mouseY - bodyTop - dragOffsetY) / Math.max(1, BODY_H - thumbH), 0.0, 1.0);
                    gridScrollY = (int) Math.round(frac * maxScroll);
                }
                return true;
            }
            if (draggingCatScroll) {
                int maxScroll = maxCatScrollY();
                if (maxScroll > 0) {
                    int thumbH = Math.max(12, (BODY_H * BODY_H) / (BODY_H + maxScroll));
                    double frac = Mth.clamp((mouseY - bodyTop - dragOffsetY) / Math.max(1, BODY_H - thumbH), 0.0, 1.0);
                    catScrollY = (int) Math.round(frac * maxScroll);
                }
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingGridScroll || draggingCatScroll) {
            draggingGridScroll = false;
            draggingCatScroll = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (selectedProduct == null) {
            int bodyTop = topPos + BODY_Y;
            int sidebarLeft = leftPos + SIDEBAR_X;
            int gridLeft = leftPos + GRID_X;
            int delta = scrollY > 0 ? -SCROLL_STEP : SCROLL_STEP;

            if (inRect(mouseX, mouseY, sidebarLeft - 1, bodyTop, SIDEBAR_W + 2, BODY_H)) {
                catScrollY = Mth.clamp(catScrollY + delta, 0, maxCatScrollY());
                return true;
            }
            if (inRect(mouseX, mouseY, gridLeft, bodyTop, GRID_CONTENT_W + 4, BODY_H)) {
                gridScrollY = Mth.clamp(gridScrollY + delta, 0, maxGridScrollY());
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onBackPressed();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static long safeMultiply(long a, long b) {
        try {
            return Math.multiplyExact(a, b);
        } catch (ArithmeticException e) {
            return -1L;
        }
    }

    private static String formatCompact(long value) {
        if (value >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fB", value / 1_000_000_000.0);
        }
        if (value >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", value / 1_000_000.0);
        }
        if (value >= 10_000L) {
            return String.format(Locale.US, "%.1fk", value / 1_000.0);
        }
        return NUM_FMT.format(value);
    }
}
*///?}
