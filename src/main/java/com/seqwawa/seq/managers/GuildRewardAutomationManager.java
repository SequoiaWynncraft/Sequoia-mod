package com.seqwawa.seq.managers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeLines;
import com.seqwawa.seq.chat.NoticeTopic;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.PacketTextNormalizer;

public final class GuildRewardAutomationManager {
    private static final String GUILD_MANAGE_COMMAND = "gu manage";
    private static final String CINFRASCITIZEN = "cinfrascitizen";
    private static final String GUILD_ROOT_TITLE_PREFIX = "sequoia [lv.";
    private static final String NEXT_PAGE_LABEL = "next page";
    private static final int MENU_WAIT_TIMEOUT_TICKS = 80;
    private static final int PAGE_WAIT_TIMEOUT_TICKS = 40;
    private static final int MAX_PAGE_ADVANCES = 12;
    private static final int MENU_NAVIGATION_DELAY_TICKS = 8;
    private static final int TARGET_STABILIZE_TICKS = 8;
    private static final int MAX_CLICKS_PER_RUN = 256;
    private static final String INSUFFICIENT_EMERALDS_MESSAGE =
            "your guild does not have enough emeralds to send a reward.";
    private static final Pattern REWARD_ACTION_PATTERN = Pattern.compile(
            "(?i)^press\\s+(\\d+)\\s+to\\s+send\\s+([\\d, ]+|an?|one)\\s+(.+?)$");

    private ActiveTask activeTask;

    public CompletableFuture<AutomationResult> sendAllEmeraldsToCinfrascitizen() {
        return start(RewardRequest.emeralds(CINFRASCITIZEN));
    }

    public CompletableFuture<AutomationResult> sendAllEmeraldsToCinfrascitizenInCurrentMenu() {
        return start(RewardRequest.emeralds(CINFRASCITIZEN), false);
    }

    public CompletableFuture<AutomationResult> sendTome(String username) {
        return start(RewardRequest.tome(username));
    }

    public CompletableFuture<AutomationResult> sendAspects(String username, long amount) {
        return start(RewardRequest.aspects(username, amount));
    }

    public CompletableFuture<AutomationResult> start(RewardRequest request) {
        return start(request, true);
    }

    private CompletableFuture<AutomationResult> start(RewardRequest request, boolean openGuildManage) {
        Objects.requireNonNull(request, "request");
        CompletableFuture<AutomationResult> future = new CompletableFuture<>();
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> startOnClientThread(request, future, openGuildManage));
        return future;
    }

    private void startOnClientThread(
            RewardRequest request, CompletableFuture<AutomationResult> future, boolean openGuildManage) {
        if (activeTask != null) {
            completeRejected(future, "Another guild reward command is already running.");
            return;
        }
        if (request.amount() <= 0) {
            completeRejected(future, "Reward amount must be greater than zero.");
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.connection == null) {
            completeRejected(future, "Could not open guild manage menu: no player connection is available.");
            return;
        }
        if (minecraft.gameMode == null) {
            completeRejected(future, "Could not send guild reward: no game mode is available.");
            return;
        }

        AbstractContainerMenu currentMenu = currentMenu();
        boolean currentMenuLooksUsable = currentMenu != null
                && (findTargetSlot(currentMenu, request.targetUsername()) != null
                        || findGuildRootSlot(currentMenu) != null
                        || findNextPageSlot(currentMenu) != null
                        || GuildStorageTracker.extractCurrentEmeralds(currentMenu).isPresent());
        activeTask = new ActiveTask(
                request,
                future,
                currentMenu == null ? -1 : currentMenu.containerId,
                currentMenuLooksUsable,
                minecraft.getUser().getName(),
                openGuildManage ? State.WAIT_FOR_MENU : State.FIND_TARGET);
        if (openGuildManage) {
            minecraft.player.connection.sendCommand(GUILD_MANAGE_COMMAND);
            notifyPlayer(NoticeTopic.GUILD.normal("Opening guild manage menu for " + request.targetUsername() + "..."));
        }
        SeqClient.LOGGER.info("[GuildReward] Started automation type={} target={} amount={}",
                request.type(),
                request.targetUsername(),
                request.amount());
    }

    private void completeRejected(CompletableFuture<AutomationResult> future, String message) {
        notifyPlayer(NoticeTopic.GUILD.error(message));
        future.complete(AutomationResult.failure(message));
    }

    public void tick() {
        if (activeTask == null) {
            return;
        }
        activeTask.tick();
        if (activeTask.done()) {
            activeTask = null;
        }
    }

    public boolean isRunning() {
        return activeTask != null;
    }

    public void onSystemChat(Component message) {
        if (activeTask == null) {
            return;
        }
        if (isInsufficientEmeraldsMessage(message)) {
            activeTask.recordInsufficientEmeralds();
        }

        GuildStorageTracker.RewardGrant rewardGrant = GuildStorageTracker.parseRewardGrant(message);
        if (rewardGrant != null) {
            activeTask.recordRewardGrant(rewardGrant);
        }
    }

    static boolean isInsufficientEmeraldsMessage(Component message) {
        String normalized = PacketTextNormalizer.normalizeForParsing(message == null ? null : message.getString());
        return normalized.toLowerCase(Locale.ROOT).contains(INSUFFICIENT_EMERALDS_MESSAGE);
    }

    static List<RewardAction> parseRewardActions(List<String> loreLines) {
        List<RewardAction> actions = new ArrayList<>();
        if (loreLines == null) {
            return actions;
        }

        for (String rawLine : loreLines) {
            String line = PacketTextNormalizer.normalizeForParsing(rawLine);
            Matcher matcher = REWARD_ACTION_PATTERN.matcher(line);
            if (!matcher.matches()) {
                continue;
            }

            int keyNumber = parseInt(matcher.group(1));
            long amount = parseAmount(matcher.group(2));
            RewardType type = RewardType.fromLoreLabel(matcher.group(3));
            if (keyNumber <= 0 || amount <= 0 || type == null) {
                continue;
            }
            actions.add(new RewardAction(type, keyNumber - 1, amount));
        }
        return actions;
    }

    private static int parseInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static long parseAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("a".equals(normalized) || "an".equals(normalized) || "one".equals(normalized)) {
            return 1;
        }
        try {
            return Long.parseLong(normalized.replace(",", "").replace(" ", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Slot findTargetSlot(AbstractContainerMenu menu, String targetUsername) {
        if (menu == null || targetUsername == null || targetUsername.isBlank()) {
            return null;
        }
        String normalizedTarget = targetUsername.trim().toLowerCase(Locale.ROOT);
        for (Slot slot : menu.slots) {
            if (slot == null || !slot.hasItem()) {
                continue;
            }
            if (slot.getItem().getHoverName().getString().toLowerCase(Locale.ROOT).contains(normalizedTarget)) {
                return slot;
            }
        }
        return null;
    }

    private static Slot findNextPageSlot(AbstractContainerMenu menu) {
        if (menu == null) {
            return null;
        }
        for (Slot slot : menu.slots) {
            if (slot == null || !slot.hasItem()) {
                continue;
            }
            if (stackTextLines(slot.getItem()).stream()
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .anyMatch(line -> line.contains(NEXT_PAGE_LABEL))) {
                return slot;
            }
        }
        return null;
    }

    private static Slot findGuildRootSlot(AbstractContainerMenu menu) {
        if (menu == null) {
            return null;
        }
        for (Slot slot : menu.slots) {
            if (slot == null || !slot.hasItem()) {
                continue;
            }
            String title = PacketTextNormalizer.normalizeForParsing(slot.getItem().getHoverName().getString())
                    .toLowerCase(Locale.ROOT);
            if (title.startsWith(GUILD_ROOT_TITLE_PREFIX)) {
                return slot;
            }
        }
        return null;
    }

    private static List<String> stackTextLines(ItemStack stack) {
        List<String> lines = new ArrayList<>();
        if (stack == null || stack.isEmpty()) {
            return lines;
        }
        lines.add(PacketTextNormalizer.normalizeForParsing(stack.getHoverName().getString()));
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                lines.add(PacketTextNormalizer.normalizeForParsing(line.getString()));
            }
        }
        return lines;
    }

    private static Optional<RewardAction> findRewardAction(ItemStack stack, RewardType type) {
        return parseRewardActions(stackTextLines(stack)).stream()
                .filter(action -> action.type() == type)
                .findFirst();
    }

    private static AbstractContainerMenu currentMenu() {
        if (!(Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> containerScreen)) {
            return null;
        }
        return containerScreen.getMenu();
    }

    private static void clickSlot(AbstractContainerMenu menu, Slot slot, int button, ClickType clickType) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, button, clickType, minecraft.player);
    }

    private static void notifyPlayer(Notice notice) {
        NoticeLines.show(notice);
    }

    public enum RewardType {
        EMERALDS("emeralds"),
        ASPECT("aspects"),
        TOME("guild tome");

        private final String displayName;

        RewardType(String displayName) {
            this.displayName = displayName;
        }

        String displayName() {
            return displayName;
        }

        static RewardType fromLoreLabel(String rawLabel) {
            if (rawLabel == null) {
                return null;
            }
            String label = rawLabel.trim().toLowerCase(Locale.ROOT);
            if (label.startsWith("emerald")) {
                return EMERALDS;
            }
            if (label.startsWith("aspect")) {
                return ASPECT;
            }
            if (label.contains("tome")) {
                return TOME;
            }
            return null;
        }
    }

    public record RewardRequest(RewardType type, String targetUsername, long amount) {
        static RewardRequest emeralds(String targetUsername) {
            return new RewardRequest(RewardType.EMERALDS, targetUsername, Long.MAX_VALUE);
        }

        static RewardRequest tome(String targetUsername) {
            return new RewardRequest(RewardType.TOME, targetUsername, 1);
        }

        static RewardRequest aspects(String targetUsername, long amount) {
            return new RewardRequest(RewardType.ASPECT, targetUsername, amount);
        }
    }

    public record AutomationResult(boolean success, String message) {
        static AutomationResult success(String message) {
            return new AutomationResult(true, message);
        }

        static AutomationResult failure(String message) {
            return new AutomationResult(false, message);
        }
    }

    record RewardAction(RewardType type, int hotbarButton, long amountPerClick) {}

    private static RewardClickController createRewardClickController(
            RewardRequest request, String localUsername) {
        return switch (request.type()) {
            case EMERALDS -> PacedRewardClickController.emeralds(request.amount());
            case ASPECT -> new AspectAwardWaveController(
                    request.amount(), localUsername, request.targetUsername());
            case TOME -> PacedRewardClickController.tomes(request.amount());
        };
    }

    private final class ActiveTask {
        private final RewardRequest request;
        private final CompletableFuture<AutomationResult> future;
        private final int initialContainerId;
        private final boolean initialMenuAllowed;
        private final RewardClickController rewardClickController;
        private State state = State.WAIT_FOR_MENU;
        private int ticksInState;
        private int pageAdvances;
        private int clicksSent;
        private int missingRewardActionTicks;
        private boolean done;

        private ActiveTask(
                RewardRequest request,
                CompletableFuture<AutomationResult> future,
                int initialContainerId,
                boolean initialMenuAllowed,
                String localUsername,
                State initialState) {
            this.request = request;
            this.future = future;
            this.initialContainerId = initialContainerId;
            this.initialMenuAllowed = initialMenuAllowed;
            this.state = initialState;
            this.rewardClickController = createRewardClickController(request, localUsername);
        }

        private void tick() {
            if (done) {
                return;
            }
            ticksInState++;
            switch (state) {
                case WAIT_FOR_MENU -> tickWaitForMenu();
                case ENTER_GUILD_MEMBERS -> tickEnterGuildMembers();
                case WAIT_AFTER_GUILD_SELECT -> tickWaitAfterGuildSelect();
                case FIND_TARGET -> tickFindTarget();
                case WAIT_AFTER_TARGET_FOUND -> tickWaitAfterTargetFound();
                case WAIT_AFTER_PAGE -> tickWaitAfterPage();
                case CLICK_REWARD -> tickClickReward();
            }
        }

        private void tickWaitForMenu() {
            AbstractContainerMenu menu = currentMenu();
            if (menu != null && (initialMenuAllowed || menu.containerId != initialContainerId)) {
                transition(State.ENTER_GUILD_MEMBERS);
                return;
            }
            if (ticksInState >= MENU_WAIT_TIMEOUT_TICKS) {
                fail("Timed out waiting for /gu manage to open.");
            }
        }

        private void tickEnterGuildMembers() {
            AbstractContainerMenu menu = currentMenu();
            if (menu == null) {
                fail("Guild manage menu closed before selecting Sequoia.");
                return;
            }
            if (findTargetSlot(menu, request.targetUsername()) != null || findNextPageSlot(menu) != null) {
                transition(State.FIND_TARGET);
                return;
            }

            Slot guildSlot = findGuildRootSlot(menu);
            if (guildSlot == null) {
                fail("Could not find the Sequoia guild entry in /gu manage.");
                return;
            }

            clickSlot(menu, guildSlot, 0, ClickType.PICKUP);
            SeqClient.LOGGER.debug("[GuildReward] Selected Sequoia guild entry at slot {}", guildSlot.index);
            transition(State.WAIT_AFTER_GUILD_SELECT);
        }

        private void tickWaitAfterGuildSelect() {
            if (ticksInState >= MENU_NAVIGATION_DELAY_TICKS) {
                transition(State.FIND_TARGET);
            }
        }

        private void tickFindTarget() {
            AbstractContainerMenu menu = currentMenu();
            if (menu == null) {
                fail("Guild manage menu closed before " + request.targetUsername() + " was found.");
                return;
            }

            Slot targetSlot = findTargetSlot(menu, request.targetUsername());
            if (targetSlot != null) {
                transition(State.WAIT_AFTER_TARGET_FOUND);
                return;
            }

            Slot nextPageSlot = findNextPageSlot(menu);
            if (nextPageSlot == null) {
                fail("Could not find " + request.targetUsername() + " in the guild manage menu.");
                return;
            }
            if (pageAdvances >= MAX_PAGE_ADVANCES) {
                fail("Stopped after checking too many guild manage pages.");
                return;
            }

            clickSlot(menu, nextPageSlot, 0, ClickType.PICKUP);
            pageAdvances++;
            SeqClient.LOGGER.debug("[GuildReward] Advanced to next page while searching for {}", request.targetUsername());
            transition(State.WAIT_AFTER_PAGE);
        }

        private void tickWaitAfterTargetFound() {
            AbstractContainerMenu menu = currentMenu();
            if (menu == null) {
                fail("Guild manage menu closed before rewards were sent.");
                return;
            }

            Slot targetSlot = findTargetSlot(menu, request.targetUsername());
            if (targetSlot == null) {
                transition(State.FIND_TARGET);
                return;
            }

            if (findRewardAction(targetSlot.getItem(), request.type()).isEmpty()) {
                if (ticksInState >= MENU_WAIT_TIMEOUT_TICKS) {
                    fail("Timed out waiting for " + request.targetUsername() + "'s reward actions to load.");
                }
                return;
            }

            if (ticksInState >= TARGET_STABILIZE_TICKS) {
                transition(State.CLICK_REWARD);
            }
        }

        private void tickWaitAfterPage() {
            if (ticksInState >= MENU_NAVIGATION_DELAY_TICKS) {
                transition(State.FIND_TARGET);
                return;
            }
            if (ticksInState >= PAGE_WAIT_TIMEOUT_TICKS) {
                fail("Timed out waiting for the next guild manage page.");
            }
        }

        private void tickClickReward() {
            RewardClickController.NextAction nextAction = rewardClickController.tick();
            switch (nextAction) {
                case WAIT -> {
                    return;
                }
                case COMPLETE -> {
                    succeed(successMessage());
                    return;
                }
                case STALLED -> {
                    fail(rewardClickController.stalledMessage());
                    return;
                }
                case CLICK -> {
                    // Continue below once the target slot and action are available.
                }
            }

            AbstractContainerMenu menu = currentMenu();
            if (menu == null) {
                fail("Guild manage menu closed before rewards were sent.");
                return;
            }

            Slot targetSlot = findTargetSlot(menu, request.targetUsername());
            if (targetSlot == null) {
                transition(State.FIND_TARGET);
                return;
            }

            Optional<RewardAction> action = findRewardAction(targetSlot.getItem(), request.type());
            if (action.isEmpty()) {
                missingRewardActionTicks++;
                if (missingRewardActionTicks >= MENU_WAIT_TIMEOUT_TICKS) {
                    fail("Timed out waiting for the " + request.type().displayName() + " action for "
                            + request.targetUsername() + ".");
                }
                return;
            }
            missingRewardActionTicks = 0;

            if (finiteEmeraldStorageIsEmpty(menu)) {
                succeed(successMessage());
                return;
            }
            if (clicksSent >= MAX_CLICKS_PER_RUN) {
                fail("Stopped after sending too many reward clicks.");
                return;
            }

            clickSlot(menu, targetSlot, action.get().hotbarButton(), ClickType.SWAP);
            clicksSent++;
            rewardClickController.recordClick(action.get().amountPerClick());
            SeqClient.LOGGER.debug(
                    "[GuildReward] Sent click {} type={} target={} hotbarButton={} amountPerClick={}",
                    clicksSent,
                    request.type(),
                    request.targetUsername(),
                    action.get().hotbarButton(),
                    action.get().amountPerClick());
        }

        private boolean finiteEmeraldStorageIsEmpty(AbstractContainerMenu menu) {
            if (request.type() != RewardType.EMERALDS || request.amount() == Long.MAX_VALUE) {
                return false;
            }
            OptionalLong currentEmeralds = GuildStorageTracker.extractCurrentEmeralds(menu);
            return currentEmeralds.isPresent() && currentEmeralds.getAsLong() <= 0;
        }

        private void recordRewardGrant(GuildStorageTracker.RewardGrant rewardGrant) {
            if (done) {
                return;
            }

            RewardClickController.ConfirmationProgress progress = rewardClickController.recordRewardGrant(rewardGrant);
            if (progress == null) {
                return;
            }
            SeqClient.LOGGER.debug(
                    "[GuildReward] Aspect confirmation target={} amount={} confirmed={}/{}",
                    request.targetUsername(),
                    rewardGrant.amount(),
                    progress.confirmedAmount(),
                    progress.targetAmount());
        }

        private void recordInsufficientEmeralds() {
            if (!done
                    && state == State.CLICK_REWARD
                    && rewardClickController.recordInsufficientEmeralds()) {
                SeqClient.LOGGER.debug(
                        "[GuildReward] Wynncraft reported empty emerald storage after {} clicks", clicksSent);
                succeed(successMessage());
            }
        }

        private String successMessage() {
            return switch (request.type()) {
                case EMERALDS -> "Finished sending emeralds to " + request.targetUsername() + ".";
                case ASPECT -> "Confirmed at least " + request.amount() + " aspect(s) awarded to "
                        + request.targetUsername() + ".";
                case TOME -> "Finished sending 1 guild tome to " + request.targetUsername() + ".";
            };
        }

        private void transition(State nextState) {
            if (state == State.CLICK_REWARD && nextState != State.CLICK_REWARD) {
                missingRewardActionTicks = 0;
            }
            state = nextState;
            ticksInState = 0;
        }

        private void succeed(String message) {
            done = true;
            notifyPlayer(NoticeTopic.GUILD.normal(message));
            future.complete(AutomationResult.success(message));
            SeqClient.LOGGER.info(
                    "[GuildReward] Completed automation type={} target={} clicks={}",
                    request.type(),
                    request.targetUsername(),
                    clicksSent);
        }

        private void fail(String message) {
            done = true;
            notifyPlayer(NoticeTopic.GUILD.error(message));
            future.complete(AutomationResult.failure(message));
            SeqClient.LOGGER.warn("[GuildReward] {}", message);
        }

        private boolean done() {
            return done;
        }
    }

    private enum State {
        WAIT_FOR_MENU,
        ENTER_GUILD_MEMBERS,
        WAIT_AFTER_GUILD_SELECT,
        FIND_TARGET,
        WAIT_AFTER_TARGET_FOUND,
        WAIT_AFTER_PAGE,
        CLICK_REWARD
    }
}
