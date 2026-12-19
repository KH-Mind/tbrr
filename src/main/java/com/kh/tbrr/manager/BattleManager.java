package com.kh.tbrr.manager;

import com.kh.tbrr.data.models.Item;
import com.kh.tbrr.data.models.CombatConditionData;
import com.kh.tbrr.data.ItemRegistry;
import com.kh.tbrr.data.CombatConditionRegistry;
import com.kh.tbrr.ui.GameUI;
import com.kh.tbrr.ui.JavaFXUI;

import com.kh.tbrr.core.GameState;

import java.util.Random;

import com.kh.tbrr.data.models.Player;
import com.kh.tbrr.data.models.*;
import com.kh.tbrr.data.*;
import com.kh.tbrr.utils.*;

public class BattleManager {

    /** 戦闘の終了結果を表すenum */
    public enum BattleResult {
        VICTORY, // 敵を倒した
        DEFEAT, // 戦闘不能になった
        FLED // 逃走成功
    }

    /** 最後の戦闘結果（EventProcessorから参照する） */
    private BattleResult lastResult = BattleResult.DEFEAT;
    private GameUI ui;
    private Player player;
    private BattleState state;

    private DataManager dataManager;
    private Random random;
    /** 開発者モード（アビリティ無制限モードの判定用。null可） */
    private final com.kh.tbrr.system.DeveloperMode developerMode;

    /** usesPerBattle の不正値を警告済みのアビリティID（毎ターンの重複出力防止。1アビリティにつき初回のみ） */
    private static final java.util.Set<String> warnedInvalidUsesAbilityIds = new java.util.HashSet<>();

    public BattleManager(GameUI ui, Player player, com.kh.tbrr.system.DeveloperMode developerMode,
            DataManager dataManager) {
        this.ui = ui;
        this.player = player;
        this.developerMode = developerMode;
        this.dataManager = dataManager;
        this.random = new Random();
    }

    public BattleState getState() {
        return state;
    }

    public String getDeathCause() {
        if (state != null && state.getCurrentEnemy() != null) {
            String cause = state.getCurrentEnemy().getDeathCause();
            return (cause != null && !cause.isEmpty()) ? cause : "generic";
        }
        return "generic";
    }

    public BattleResult getLastResult() {
        return lastResult;
    }

    /**
     * 現在のプレイヤーの恒常特徴（Trait）と、装備由来のTrait、スタンスから得られる一時特徴を合算して返す。
     */
    private java.util.List<TraitData> getActivePlayerTraits() {
        java.util.List<TraitData> list = new java.util.ArrayList<>();
        // getEffectiveTraits() により永続Trait + 装備由来Traitを合算して取得
        for (String id : player.getEffectiveTraits()) {
            TraitData trait = TraitRegistry.getTraitById(id);
            if (trait != null)
                list.add(trait);
        }

        // スタンスからの一時特徴を合算
        if (state != null) {
            String stanceName = state.getCurrentPlayerStance();
            StanceData sd = CombatDataLoader.getStanceByName(stanceName);
            if (sd != null && sd.getGrantedTraitIds() != null) {
                for (String id : sd.getGrantedTraitIds()) {
                    TraitData trait = TraitRegistry.getTraitById(id);
                    if (trait != null)
                        list.add(trait);
                }
            }
        }
        return list;
    }

    /**
     * 現在の敵の特徴（Trait）を返す（将来の敵のスタンス実装等を見据えた一元化）。
     */
    private java.util.List<TraitData> getActiveEnemyTraits() {
        java.util.List<TraitData> list = new java.util.ArrayList<>();
        if (state != null && state.getCurrentEnemy() != null && state.getCurrentEnemy().getTraits() != null) {
            for (String id : state.getCurrentEnemy().getTraits()) {
                TraitData trait = TraitRegistry.getTraitById(id);
                if (trait != null)
                    list.add(trait);
            }
        }
        return list;
    }

    public BattleResult startBattle(String enemyId, GameState gameState) {
        state = new BattleState();
        CombatConditionRegistry.loadAll(); // 戦闘用状態異常データの読み込み
        CombatDataLoader.loadAllTraits(); // 特徴（Trait）データの読み込み（二重読み込み防止済み）
        CombatDataLoader.loadAllStances(); // スタンスデータの読み込み（UI表示名からの自動検索用）

        // 使用可能なスタンスリストを構築してUIに渡す
        java.util.List<String> stanceNames = new java.util.ArrayList<>();
        for (StanceData sd : CombatDataLoader.getAllStances()) {
            if (sd.isDefault()
                    || (player.getEffectiveStances() != null && player.getEffectiveStances().contains(sd.getId()))) {
                stanceNames.add(sd.getName());
            }
        }
        ui.updateAvailableStances(stanceNames);

        EnemyData enemy = dataManager.loadEnemyData(enemyId);
        if (enemy == null) {
            ui.print("【エラー】敵データの読み込みに失敗しました: " + enemyId);
            return lastResult;
        }

        // --- 脅威度スケーリングの適用 ---
        // scalingブロックがある場合のみ計算する。ない敵（ボス・固有敵等）は固定強度のまま。
        // threat_level statusEffectには「フロア由来 + イベント由来」の合算値が入っている。
        if (enemy.getScaling() != null) {
            int totalThreat = player.getStatusEffectValue("threat_level");

            if (totalThreat > 0) {
                EnemyData.EnemyScaling sc = enemy.getScaling();
                int newHp = enemy.getMaxHp() + totalThreat * sc.getHpPerLevel();
                enemy.setMaxHp(newHp);
                enemy.setHp(newHp);
                enemy.setMight(enemy.getMight() + totalThreat * sc.getMightPerLevel());
                enemy.setInsight(enemy.getInsight() + totalThreat * sc.getInsightPerLevel());
                enemy.setFinesse(enemy.getFinesse() + totalThreat * sc.getFinessePerLevel());
                enemy.setPresence(enemy.getPresence() + totalThreat * sc.getPresencePerLevel());
                enemy.setSensuality(enemy.getSensuality() + totalThreat * sc.getSensualityPerLevel());
                if (System.getProperty("tbrr.debug") != null) {
                    System.err.println("[SCALING] " + enemy.getName()
                            + " totalThreat=" + totalThreat
                            + " HP=" + newHp + " Might=" + enemy.getMight());
                }
            }
        }

        state.setCurrentEnemy(enemy);
        if (enemy.getInitialCombatConditions() != null) {
            for (var cond : enemy.getInitialCombatConditions()) {
                applyCondition(state.getEnemyConditions(), cond.getConditionId(),
                        cond.getIntensity(), cond.getDuration());
            }
        }

        // --- SP初期化 ---
        player.setCurrentSp(player.calcInitialSp());
        enemy.setCurrentSp(enemy.getInitialSp());

        ui.print("【バトル開始！】 " + enemy.getName() + " に遭遇した！");

        if (ui instanceof JavaFXUI) {
            JavaFXUI jfxUi = (JavaFXUI) ui;
            jfxUi.setBattleMode(true);
            // サブウィンドウに戦闘情報パネルを表示する
            jfxUi.showBattlePanel();

            jfxUi.setStanceChangeListener(stanceName -> {
                HitChanceDetails pChance = getSimulatedPlayerHitChance(stanceName);
                HitChanceDetails eChance = getSimulatedEnemyHitChance();
                jfxUi.updateBattlePanel(
                        state.getTurnCount(), state.getDistance(),
                        player, enemy,
                        state.getPlayerConditions(), state.getEnemyConditions(),
                        pChance, eChance);
            });

            // 背景と敵画像の表示
            if (enemy.getBattleBackground() != null && !enemy.getBattleBackground().isEmpty()) {
                ui.showImage("background", enemy.getBattleBackground());
            } else {
                ui.showImage("background", "bg_000.png"); // デフォルトの戦闘背景
            }
            if (enemy.getImagePath() != null && !enemy.getImagePath().isEmpty()) {
                ui.showImage("enemy", enemy.getImagePath());
            }

            boolean battleEnded = false;
            while (!battleEnded) {
                ui.print(" ");
                ui.print("─── ターン " + state.getTurnCount() + " ─── [現在の相対距離: " + state.getDistance() + "]");
                ui.print("【敵】" + enemy.getName() + "（HP " + enemy.getHp() + "/" + enemy.getMaxHp() + " | SP "
                        + enemy.getCurrentSp() + "）");
                ui.print("コマンドを選択してください。");

                // サブウィンドウの戦闘情報をターン開始時に一括更新
                HitChanceDetails pChance = getSimulatedPlayerHitChance();
                HitChanceDetails eChance = getSimulatedEnemyHitChance();
                jfxUi.updateBattlePanel(
                        state.getTurnCount(), state.getDistance(),
                        player, enemy,
                        state.getPlayerConditions(), state.getEnemyConditions(),
                        pChance, eChance);
                // ターン间切りログ
                jfxUi.appendBattleLog("\u2500── ターン " + state.getTurnCount() + " ───");

                // アビリティ選択欄をこのターンの使用済み状態で作り直す（毎ターン「なし」にリセット）
                notifyAbilityListToUi();

                // 逃走可否をUIへ通知
                // 距離3以上かつcanFlee=trueなら「逃げる」を表示する
                // （後退+1で距離4に達するため、距離3からでも逃走できる）
                boolean fleeAvailable = (state.getDistance() >= 3) && enemy.isCanFlee();
                ui.updateFleeAvailability(fleeAvailable);

                BattleCommand cmd = jfxUi.getBattleCommand();
                if (cmd != null) {
                    // ターン開始時点で今回選んだスタンスをStateに記憶させておく（行動不可状態なら「なし」にリセット）
                    if (getPreventActionConditionName(state.getPlayerConditions()) != null) {
                        state.setCurrentPlayerStance("なし");
                    } else {
                        state.setCurrentPlayerStance(cmd.getStance() != null ? cmd.getStance() : "なし");
                        if (isDefendCommand(cmd)) {
                            state.setPlayerDefending(true);
                        }
                    }

                    // プレイヤーの行動順ボーナスを計算
                    int playerInitBonus = 0;
                    for (TraitData td : getActivePlayerTraits()) {
                        if (td.getInitiativeBonus() != 0)
                            playerInitBonus += td.getInitiativeBonus();
                    }
                    playerInitBonus += calcConditionInitiativeBonusForPlayer(state.getPlayerConditions());

                    // 敵の行動順ボーナスを計算
                    int enemyInitBonus = 0;
                    for (TraitData td : getActiveEnemyTraits()) {
                        if (td.getInitiativeBonus() != 0)
                            enemyInitBonus += td.getInitiativeBonus();
                    }
                    enemyInitBonus += calcConditionInitiativeBonusForEnemy(state.getEnemyConditions(), enemy);

                    // --- イニシアチブ判定（機敏 + 1d6 + ボーナス） ---
                    int playerFinesse = getCombatStat(player, "finesse");
                    int enemyFinesse = getEnemyCombatStat(enemy, "finesse");
                    int playerInitiative = playerFinesse + DiceRoller.roll("1d6") + playerInitBonus;
                    int enemyInitiative = enemyFinesse + DiceRoller.roll("1d6") + enemyInitBonus;

                    boolean playerGoesFirst = playerInitiative >= enemyInitiative;
                    String initMsg = playerGoesFirst ? "(プレイヤー先行)" : "(敵先行)";

                    String pBonusStr = playerInitBonus != 0
                            ? " (補正 " + (playerInitBonus > 0 ? "+" : "") + playerInitBonus + ")"
                            : "";
                    String eBonusStr = enemyInitBonus != 0
                            ? " (補正 " + (enemyInitBonus > 0 ? "+" : "") + enemyInitBonus + ")"
                            : "";

                    ui.print("　［行動順判定: プレイヤー " + playerInitiative + pBonusStr + " vs 敵 " + enemyInitiative + eBonusStr
                            + "］（" + initMsg + "）");

                    if (state.isPlayerDefending()) {
                        printPlayerDefendingLog();
                    }

                    if (playerGoesFirst) {
                        // プレイヤー先行
                        boolean escapeSuccess = processPlayerTurn(cmd, enemy);
                        if (escapeSuccess) {
                            lastResult = BattleResult.FLED;
                            battleEnded = true;
                            continue;
                        }
                        if (checkBattleEnd(enemy)) {
                            battleEnded = true;
                            continue;
                        }
                        // 敵のターン
                        processEnemyTurn(enemy);
                        if (checkBattleEnd(enemy)) {
                            battleEnded = true;
                            continue;
                        }
                    } else {
                        // 敵先行
                        processEnemyTurn(enemy);
                        if (checkBattleEnd(enemy)) {
                            battleEnded = true;
                            continue;
                        }
                        // プレイヤーのターン
                        boolean escapeSuccess = processPlayerTurn(cmd, enemy);
                        if (escapeSuccess) {
                            lastResult = BattleResult.FLED;
                            battleEnded = true;
                            continue;
                        }
                        if (checkBattleEnd(enemy)) {
                            battleEnded = true;
                            continue;
                        }
                    }

                    // --- ターン終了処理（ステータス更新）---
                    // --- 行動後SP自動回復（信念等のTraitによる）---
                    for (TraitData trait : getActivePlayerTraits()) {
                        ScalingData spRegen = trait.getSpRegenAfterAction();
                        if (spRegen != null) {
                            int regen = calculateSpGainForPlayer(spRegen);
                            int newSp = Math.min(com.kh.tbrr.data.models.Player.SP_MAX, player.getCurrentSp() + regen);
                            player.setCurrentSp(newSp);
                            ui.print("　→ 【" + trait.getName() + "】SP+" + regen + "（現在SP: " + newSp + "）");
                        }
                    }
                    ui.printPlayerStatus(player);
                    // プレイヤーの状態 → プレイヤーがDOT対象
                    updateConditionsForTarget(state.getPlayerConditions(), player, null);
                    // 敵の状態 → 敵がDOT対象
                    updateConditionsForTarget(state.getEnemyConditions(), null, state.getCurrentEnemy());

                    // ターン終了時に防御状態を解除（DOT決着ターンを含め次ターンへ持ち越さない）
                    state.setPlayerDefending(false);
                    state.setEnemyDefending(false);

                    // 継続ダメージ等によるHP0判定
                    if (checkBattleEnd(enemy)) {
                        battleEnded = true;
                        continue;
                    }

                    state.incrementTurn();
                    ui.refreshPlayerBasicStatus(player);
                }
            }

            // 戦闘終了時にUIを通常モードに戻す
            jfxUi.setBattleMode(false);
            jfxUi.hideBattlePanel(); // 戦闘パネルを閉じて背景画像に戻す
            ui.showImage("enemy", ""); // 敵画像を消去（非表示にする）
            player.setCurrentSp(0); // 戦闘終了時にSPをリセット

            // ★敗北時のワンクッション追加
            if (lastResult == BattleResult.DEFEAT) {
                String pName = player.getName() != null ? player.getName() : "プレイヤー";
                ui.print("【敗北】" + pName + "は力尽きた……");
                ui.waitForEnter();
            }
        }
        return lastResult;
    }

    /**
     * プレイヤーまたは敵のHPが0以下になったかを判定し、決着していれば lastResult の設定と勝利ログ出力を行って true を返す。
     * 万が一の相打ち時にHP0のまま探索へ進まないよう、プレイヤーの敗北判定を優先する。
     */
    private boolean checkBattleEnd(EnemyData enemy) {
        if (player.getHp() <= 0) {
            lastResult = BattleResult.DEFEAT;
            return true;
        }
        if (enemy.getHp() <= 0) {
            ui.print("【勝利】" + enemy.getName() + "を討ち取った！");
            lastResult = BattleResult.VICTORY;
            return true;
        }
        return false;
    }

    /**
     * アビリティがリスト式自動アップグレードに対応している場合、プレイヤーの所持数に応じて上位のアビリティデータに変換して返す。
     * 条件を満たさない場合は元のアビリティデータをそのまま返す。
     */
    public static AbilityData resolveAbilityUpgradeStatic(AbilityData baseAbility, Player player) {
        if (baseAbility != null && baseAbility.isCountAbilityAsLevel() && baseAbility.getUpgrades() != null) {
            int level = 0;
            if (player != null && player.getEffectiveAbilities() != null) {
                // 所持リストの中から同じIDのアビリティを数える
                for (String id : player.getEffectiveAbilities()) {
                    if (id.equals(baseAbility.getId())) {
                        level++;
                    }
                }
            }

            if (level > 1) {
                int maxLevel = 1;
                for (String key : baseAbility.getUpgrades().keySet()) {
                    try {
                        int k = Integer.parseInt(key);
                        if (k <= level && k > maxLevel) {
                            maxLevel = k;
                        }
                    } catch (NumberFormatException e) {
                        // 数値としてパースできないキーは無視
                    }
                }

                if (maxLevel > 1) {
                    String upgradedId = baseAbility.getUpgrades().get(String.valueOf(maxLevel));
                    if (upgradedId != null) {
                        AbilityData upgraded = CombatDataLoader.getAbility(upgradedId);
                        if (upgraded != null) {
                            return upgraded;
                        }
                    }
                }
            }
        }
        return baseAbility;
    }

    /**
     * 防御コマンド（技未選択かつアクションが「防御」）かどうかを判定する。
     */
    private boolean isDefendCommand(BattleCommand cmd) {
        return cmd != null
                && (cmd.getSpecial() == null || "なし".equals(cmd.getSpecial()))
                && "防御".equals(cmd.getAction());
    }

    /**
     * 防御姿勢に入った旨のログを出力する（キャラ名未設定時は「プレイヤー」）。
     */
    private void printPlayerDefendingLog() {
        String pName = (player.getName() != null && !player.getName().isEmpty()) ? player.getName() : "プレイヤー";
        ui.print("　" + pName + "は身を固めている。（防御姿勢）");
    }

    /**
     * アクション解決フェーズでアビリティ（通常攻撃または技）を実行するコマンドかどうかを判定する。
     * 移動専用技ターン時の通常ムーブスキップ判定と [3] アクション解決で共通使用する。
     */
    private boolean isExecutingActionAbility(BattleCommand cmd) {
        if (cmd == null) {
            return false;
        }
        String action = cmd.getAction();
        if ("逃げる".equals(action) || "全力移動".equals(action) || isDefendCommand(cmd)) {
            return false;
        }
        return "攻撃".equals(action) || (cmd.getSpecial() != null && !"なし".equals(cmd.getSpecial()));
    }

    /**
     * 移動専用技（check == null かつ forceDistanceTo != null）を実行するターンで、
     * 通常ムーブをスキップすべきかどうかを判定する。
     */
    private boolean shouldSkipNormalMoveForMovementAbility(BattleCommand cmd, AbilityData ability) {
        return isExecutingActionAbility(cmd)
                && ability != null
                && ability.getCheck() == null
                && ability.getForceDistanceTo() != null;
    }

    /** このターンに使用するアビリティの解決結果（実行する解決後ID と 使用回数の管理キー）。 */
    private static class ResolvedAbility {
        /** 実際に実行するアビリティID（アップグレード解決後） */
        final String abilityId;
        /** 使用回数の管理キー（アップグレード元のベースID。ベースIDを持たない置き換えは解決後IDそのまま） */
        final String usageKey;

        ResolvedAbility(String abilityId, String usageKey) {
            this.abilityId = abilityId;
            this.usageKey = usageKey;
        }
    }

    /**
     * コマンド（技名・スタンスの上書き）から、このターン使用するアビリティを副作用なしで解決する。
     */
    private ResolvedAbility resolvePlayerAbility(BattleCommand cmd, StanceData stanceData) {
        String abilityId = "basic_attack";
        String usageKey = abilityId;
        if (cmd.getSpecial() != null && !cmd.getSpecial().equals("なし")) {
            if (player.getEffectiveAbilities() != null) {
                for (String id : player.getEffectiveAbilities()) {
                    AbilityData data = CombatDataLoader.getAbility(id);
                    // アップグレード版がある場合は解決してから名前を比較する
                    data = resolveAbilityUpgradeStatic(data, player);
                    if (data != null && data.getName().equals(cmd.getSpecial())) {
                        abilityId = data.getId();
                        usageKey = id; // 所持リスト上のID＝アップグレード元のベースID
                        break;
                    }
                }
            }
        }
        if (stanceData != null && stanceData.getOverrideAbilityId() != null
                && !stanceData.getOverrideAbilityId().isEmpty()) {
            abilityId = stanceData.getOverrideAbilityId();
            usageKey = abilityId;
        }
        return new ResolvedAbility(abilityId, usageKey);
    }

    // ========== アビリティの1戦闘あたりの使用回数制限（プレイヤー専用） ==========

    /** 無制限モード（開発者モード有効かつ unlimited ON）かどうか。 */
    private boolean isUnlimitedAbilitiesMode() {
        return developerMode != null && developerMode.isUnlimitedAbilities();
    }

    /**
     * 解決後アビリティの1戦闘あたりの使用上限を返す（-1 = 無制限）。
     * 省略（null）は1回。0や-2以下の不正値は安全側の1回として扱い、初回のみ警告ログを出す。
     */
    private static int resolveUsesLimit(AbilityData ability) {
        Integer uses = ability.getUsesPerBattle();
        if (uses == null) {
            return 1;
        }
        if (uses == -1 || uses >= 1) {
            return uses;
        }
        if (warnedInvalidUsesAbilityIds.add(ability.getId())) {
            System.err.println("[WARNING] アビリティ '" + ability.getId() + "' の usesPerBattle が不正値です（"
                    + uses + "）。1回制限として扱います。");
        }
        return 1;
    }

    /** このアビリティが今戦闘で使用上限に達しているか（無制限モード中・無制限アビリティは常に false）。 */
    private boolean isAbilityUsedUp(String usageKey, AbilityData ability) {
        if (isUnlimitedAbilitiesMode()) {
            return false;
        }
        int limit = resolveUsesLimit(ability);
        return limit != -1 && state.getAbilityUseCount(usageKey) >= limit;
    }

    /** 使用回数を1消費する（無制限モード中・無制限アビリティは記録しない）。 */
    private void consumeAbilityUse(String usageKey, AbilityData ability) {
        if (!isUnlimitedAbilitiesMode() && resolveUsesLimit(ability) != -1) {
            state.recordAbilityUse(usageKey);
        }
    }

    /**
     * 戦闘コマンドのアビリティ選択欄へ、所持順・名前重複排除済みの一覧と使用済み名を通知する。
     * 使用済みの判定は {@link #isAbilityUsedUp} に一元化している。
     */
    private void notifyAbilityListToUi() {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        java.util.Set<String> usedNames = new java.util.HashSet<>();
        if (player.getEffectiveAbilities() != null) {
            for (String id : player.getEffectiveAbilities()) {
                AbilityData data = resolveAbilityUpgradeStatic(CombatDataLoader.getAbility(id), player);
                if (data == null) {
                    continue;
                }
                // 同名は先頭の所持IDを採用（resolvePlayerAbility の名前一致と同じ規則）
                if (names.add(data.getName()) && isAbilityUsedUp(id, data)) {
                    usedNames.add(data.getName());
                }
            }
        }
        ui.updateBattleAbilityList(new java.util.ArrayList<>(names), usedNames);
    }

    /**
     * 距離0から離脱するプレイヤーに対する敵の機会攻撃（VIGILANCE）を判定・実行する。
     *
     * @return 手番継続可否（true = 継続、false = 機会攻撃によりプレイヤーHPが0以下になり中断）
     */
    private boolean checkAndExecuteEnemyOpportunityAttack(EnemyData enemy) {
        boolean enemyCanOpportunityAttack = enemy != null
                && enemy.getHp() > 0
                && getPreventActionConditionName(state.getEnemyConditions()) == null
                && getActiveEnemyTraits().stream()
                        .anyMatch(t -> t != null && "SYSTEMIC".equals(t.getType())
                                && "VIGILANCE".equals(t.getSystemicEffect()));
        if (enemyCanOpportunityAttack) {
            ui.print("　［機会攻撃］" + enemy.getName() + "は離脱の隙を見逃さなかった！");
            executeEnemyOpportunityAttack(player);
        }
        return player.getHp() > 0;
    }

    private boolean processPlayerTurn(BattleCommand cmd, EnemyData enemy) {
        // --- 行動宣言ログ出力（副作用なしのアビリティ解決 → 実移動方向算出 → 宣言ログ出力）---
        String stanceName = cmd.getStance();
        StanceData stanceData = CombatDataLoader.getStanceByName(stanceName);
        ResolvedAbility resolved = resolvePlayerAbility(cmd, stanceData);
        String abilityId = resolved.abilityId;
        AbilityData ability = CombatDataLoader.getAbility(abilityId);

        BattleMove battleMove = BattleMove.fromLabel(cmd.getMove());
        int moveAmount = "全力移動".equals(cmd.getAction()) ? 2 : 1;
        boolean skipNormalMove = shouldSkipNormalMoveForMovementAbility(cmd, ability);
        String resolvedMoveLabel = skipNormalMove
                ? BattleMove.STOP.getLabel()
                : battleMove.resolveDirectionLabel(state.getDistance(), moveAmount);
        ui.print("＞プレイヤーの行動: " + cmd.formatWithResolvedMove(resolvedMoveLabel));

        // --- preventAction チェック（プレイヤー）---
        String preventActionCondName = getPreventActionConditionName(state.getPlayerConditions());
        if (preventActionCondName != null) {
            state.setCurrentPlayerStance("なし");
            String pName = player.getName() != null ? player.getName() : "プレイヤー";
            ui.print("　［" + preventActionCondName + "］" + pName + "は行動できない！");
            return false;
        }

        // [0.5] 今回のターンのスタンス(構え)を保持（相手ターンの割り込み等で使用）
        state.setCurrentPlayerStance(cmd.getStance() != null ? cmd.getStance() : "なし");

        CombatBaseRules baseRules = CombatDataLoader.getBaseRules();

        // [1] スタンス（頭）の適用：AP消費とメッセージ出力（アビリティ解決は冒頭で実施済み）
        if (stanceData != null) {
            if (stanceData.getApCost() > 0) {
                player.modifyAp(-stanceData.getApCost());
            }
            if (stanceData.getMessage() != null && !stanceData.getMessage().isEmpty()) {
                ui.print(stanceData.getMessage());
            }
        }

        // ターン開始時に行動不可（睡眠等）で防御未有効だったが、敵の先攻攻撃等で起床して手番に到達した場合の有効化
        if (isDefendCommand(cmd) && !state.isPlayerDefending()) {
            state.setPlayerDefending(true);
            printPlayerDefendingLog();
        }

        if (ability == null) {
            ui.print("【エラー】アビリティデータが見つかりません: " + abilityId);
            return false;
        }

        // 武器オブジェクトを射程判定より前に取得しておく
        Item weapon = null;
        String mainWeaponId = player.getEquippedMainWeapon();
        if (mainWeaponId != null) {
            weapon = ItemRegistry.getItemById(mainWeaponId);
        }

        // [2] ムーブ（足）の解決：距離の確定
        // 移動阻害強度は後続の「逃げる」判定でも参照するため、スキップや delta==0 に関わらず取得する
        int movHindrance = getMaxConditionIntensity(state.getPlayerConditions(), "movement_hindrance");
        if (!skipNormalMove) {
            int currentDistance = state.getDistance();
            int newDistance = battleMove.calculateNewDistance(currentDistance, moveAmount);
            int delta = newDistance - currentDistance;

            if (delta != 0) {
                boolean blocked = false;
                // --- preventMovement チェック（プレイヤー）---
                String preventMoveCondName = getPreventMovementConditionName(state.getPlayerConditions());
                if (preventMoveCondName != null) {
                    ui.print("　［" + preventMoveCondName + "］足が動かず、移動できない！");
                    blocked = true;
                }

                // --- movement_hindrance チェック（プレイヤー）---
                if (!blocked && movHindrance > 0) {
                    if (random.nextInt(100) + 1 <= movHindrance) {
                        ui.print("　［移動阻害］足を取られ、移動できなかった！");
                        blocked = true;
                    }
                }

                if (!blocked) {
                    if (delta < 0) {
                        state.setDistance(newDistance);
                        ui.print("　プレイヤーは前進した。（現在距離: " + state.getDistance() + "）");
                    } else {
                        if (currentDistance == 0 && !checkAndExecuteEnemyOpportunityAttack(enemy)) {
                            return false;
                        }
                        state.setDistance(newDistance);
                        ui.print("　プレイヤーは後退した。（現在距離: " + state.getDistance() + "）");
                    }
                }
            }
        }

        // [3] アクション（腕）の解決：確定した距離に基づく判定
        String action = cmd.getAction();
        if ("逃げる".equals(action)) {
            // 逃走条件: 敵が逃走可能フラグを持ち、移動不可でなく、距離4に達し、移動阻害に引っかからないこと
            if (!enemy.isCanFlee()) {
                ui.print("　この敵からは逃走できない！");
                return false;
            }
            String preventMoveCondName = getPreventMovementConditionName(state.getPlayerConditions());
            if (preventMoveCondName != null) {
                ui.print("　［" + preventMoveCondName + "］足が動かず、逃走できない！");
                return false;
            }
            if (state.getDistance() < 4) {
                ui.print("　逃走するには距離が足りない！（距離4まで離れる必要がある）");
                return false;
            }
            if (movHindrance > 0 && random.nextInt(100) + 1 <= movHindrance) {
                ui.print("　［移動阻害］足を取られ、逃走できなかった！");
                return false;
            }
            ui.print("　戦闘から逃走した！");
            return true;
        }

        if (isDefendCommand(cmd)) {
            return false;
        }

        if ("全力移動".equals(action)) {
            ui.print("　攻撃を行わず、全力で機動した。");
            return false;
        }

        if (isExecutingActionAbility(cmd)) {
            String pName = player.getName() != null ? player.getName() : "プレイヤー";

            // --- 使用済み二重防御（UI実装に依存しない。上限到達済みなら不発で終了）---
            if (isAbilityUsedUp(resolved.usageKey, ability)) {
                ui.print("　［" + ability.getName() + "］はこの戦闘ではもう使用できない！");
                return false;
            }

            // --- action_hindrance チェック（プレイヤー）---
            int actHindrance = getMaxConditionIntensity(state.getPlayerConditions(), "action_hindrance");
            if (actHindrance > 0) {
                if (random.nextInt(100) + 1 <= actHindrance) {
                    ui.print("　［行動阻害］体の自由が利かず、行動できなかった！");
                    return false;
                }
            }

            // --- disabledTags（沈黙等）チェック（プレイヤー：AP消費直前）---
            String disabledCondName = getDisabledTagConditionName(state.getPlayerConditions(), ability.getTags());
            if (disabledCondName != null) {
                String playerName = player.getName() != null ? player.getName() : "プレイヤー";
                ui.print("　［" + disabledCondName + "］" + playerName + "は［" + ability.getName() + "］を発動できなかった！");
                return false;
            }

            // --- 射程判定（AP消費・使用回数消費より前に行い、射程外なら何も消費せず中断する）---
            String rangeResult = resolveRangeResult(baseRules, ability, weapon, stanceData, state.getDistance());

            // 武器自動持ち替え（アビリティで明示的に許可されている場合のみ）。切り替えログはAP消費通過後に出す
            boolean autoSwitched = false;
            if ("MISS".equals(rangeResult) && Boolean.TRUE.equals(ability.getTriggerAutoWeaponSwitch())) {
                Item switchedWeapon = resolveAutoWeaponSwitch(weapon);
                if (switchedWeapon != null) {
                    // 予備武器で射程を再判定
                    String switchedRange = resolveRangeResult(baseRules, ability, switchedWeapon, stanceData,
                            state.getDistance());
                    if (!"MISS".equals(switchedRange)) {
                        weapon = switchedWeapon;
                        rangeResult = switchedRange;
                        autoSwitched = true;
                    }
                }
            }

            if ("MISS".equals(rangeResult)) {
                ui.print("　" + enemy.getName() + "との間合いが合わず狙えない！");
                ui.print("　" + pName + "は行動を中断した。");
                return false;
            }

            // --- AP不足チェックと転倒処理 ---
            int originalApCost = ability.getApCost();
            int actualApCost = originalApCost;
            if (originalApCost > 0) {
                int reduction = player.getApCostReductionFor(ability.getTags());
                actualApCost = Math.max(0, originalApCost - reduction);

                if (player.getAp() < actualApCost) {
                    String playerName = player.getName() != null ? player.getName() : "プレイヤー";
                    ui.print("　" + playerName + " は満身創痍で［" + ability.getName() + "］を繰り出す気力がない……");
                    ui.print("　" + playerName + " は無様に転んでしまった！");

                    // 転倒 (prone) を1ターン付与（defaultIntensity自動補完・REFRESH適用）
                    applyCondition(state.getPlayerConditions(), "prone", 0, 1);
                    ui.print("　→ " + playerName + "は［転倒］状態になった！");

                    return false; // 以降の攻撃処理をすべて不発にする
                } else {
                    player.modifyAp(-actualApCost);
                }
            }

            // --- 使用回数の消費確定（命中の外れ・耐性による無効なども消費する）---
            consumeAbilityUse(resolved.usageKey, ability);

            // 自動持ち替えが発生した場合は、AP消費を通過したここでログを出す
            if (autoSwitched) {
                ui.print("　【武器の自動切り替え】［" + weapon.getName() + "］で攻撃を解決する。");
            }

            // 攻撃実行宣言ログ
            if ("self".equals(ability.getRangeType())) {
                ui.print("＞" + pName + "の［" + ability.getName() + "］！");
            } else {
                String wName = (weapon != null && weapon.getName() != null) ? weapon.getName() : "素手";
                ui.print("＞" + pName + "の攻撃！［" + ability.getName() + "］［" + wName + "］");
            }

            // --- 強制距離変更処理（check == null の移動専用技：距離変更 → SP回復 → 自己状態付与の順）---
            if (ability.getCheck() == null && ability.getForceDistanceTo() != null) {
                if (!applyPlayerForceDistance(ability.getForceDistanceTo(), enemy, ability)) {
                    return false;
                }
            }

            // --- SP増加処理（checkを持たないSPバフ系アビリティはここで終了）---
            ScalingData spGain = ability.getSpGain();
            if (spGain != null) {
                int gain = calculateSpGainForPlayer(spGain);
                int newSp = Math.min(com.kh.tbrr.data.models.Player.SP_MAX, player.getCurrentSp() + gain);
                player.setCurrentSp(newSp);
                ui.print("　→ " + pName + "のSPが " + gain + " 回復した！（現在SP: " + newSp + "）");
                ui.printPlayerStatus(player);
            }

            // --- 自己対象 CombatCondition 付与処理（self系アビリティ）---
            if ("self".equals(ability.getRangeType()) && ability.getApplyCombatConditions() != null) {
                for (var app : ability.getApplyCombatConditions()) {
                    int r = random.nextInt(100) + 1;
                    if (r <= app.getChance()) {
                        applyCondition(state.getPlayerConditions(), app.getConditionId(),
                                app.getIntensity(), app.getDuration());
                        CombatConditionData cData = CombatConditionRegistry.getConditionById(app.getConditionId());
                        if (cData != null) {
                            ui.print("　→ " + pName + "は［" + cData.getName() + "］状態になった！");
                        }
                    }
                }
            }

            // check が null（SPバフ・自己バフ・移動専用アビリティ等）の場合は攻撃処理を行わず終了
            if (ability.getCheck() == null) {
                return false;
            }

            // 命中判定
            String atkStatName = ability.getCheck().getAttackerStat();
            // アビリティ側の指定がなければ武器側の指定を見る。それも無ければデフォルト(finesse)
            if (atkStatName == null || atkStatName.isEmpty()) {
                if (weapon != null && weapon.getWeaponAtkStat() != null && !weapon.getWeaponAtkStat().isEmpty()) {
                    atkStatName = weapon.getWeaponAtkStat();
                } else {
                    atkStatName = "finesse";
                }
            }
            int atkStatVal = getCombatStat(player, atkStatName);

            String defStatName = ability.getCheck().getDefenderStat();
            if (defStatName == null || defStatName.isEmpty())
                defStatName = "finesse";
            int defStatVal = getEnemyCombatStat(enemy, defStatName);

            Integer overrideChance = ability.getCheck().getBaseChance();
            HitResult result = checkHit(atkStatVal, defStatVal, overrideChance, state.isEnemyDefending(),
                    state.getPlayerConditions(), state.getEnemyConditions(), getActivePlayerTraits(),
                    getActiveEnemyTraits());

            if (result.isHit) {
                // 攻撃属性タグ（アビリティのタグ + 武器継承なら武器のタグ）
                java.util.List<String> attackTags = new java.util.ArrayList<>();
                if (ability.getTags() != null)
                    attackTags.addAll(ability.getTags());
                if (Boolean.TRUE.equals(ability.getInheritWeapon()) && weapon != null && weapon.getTags() != null) {
                    attackTags.addAll(weapon.getTags());
                }

                String rawDice = ability.getCheck().getDamageDice();
                boolean isNoDamageAbility = "0".equals(rawDice) || "NONE".equalsIgnoreCase(rawDice);
                DamageResult dmgResult = null;

                if (isNoDamageAbility) {
                    // ダメージなしのデバフ専用技：ダメージ計算・ダメージログ出力をスキップし、耐性（無効・吸収）のみ判定
                    DamageModifierResult modResult = resolveAttackDamageModifier(
                            getActiveEnemyTraits(), attackTags, 0);
                    if (modResult.isAbsorb || modResult.isImmune) {
                        String modifierMsg = modResult.modifierName != null ? "（" + modResult.modifierName + "）" : "";
                        ui.print("　→ " + enemy.getName() + "には効果がなかった！" + modifierMsg);
                    } else {
                        dmgResult = new DamageResult(0, 0);
                    }
                } else {
                    // ダイス計算: 未指定・WEAPONなら武器ダイスを使用
                    String dice = rawDice;
                    boolean usesWeaponDice = (dice == null || dice.isEmpty() || "WEAPON".equalsIgnoreCase(dice));
                    if (usesWeaponDice) {
                        dice = "1d4"; // 素手/武器フォールバック
                        if (weapon != null && weapon.getDamageDice() != null && !weapon.getDamageDice().isEmpty()) {
                            dice = weapon.getDamageDice();
                        }
                    }
                    int diceRoll = DiceRoller.roll(dice);

                    // --- マスタリーの計算 ---
                    // アビリティのタグと、装備している武器のタグを合算（マージ）して判定に渡す
                    int masteryLevel = calculateMasteryLevel(attackTags);
                    int masteryDiceSum = calculateMasteryDice(masteryLevel);
                    int masteryFixedBonus = calculateMasteryFixedBonus(masteryLevel);

                    // ステータス加算計算（アビリティscalings＞武器指定＞might×0.5。自動持ち替え後のweaponを参照）
                    int scalingStatVal = calcWeaponScaling(ability, weapon);
                    int baseDamage = diceRoll + masteryDiceSum + masteryFixedBonus + scalingStatVal;

                    // クリティカル処理（BONUS判定 または ダイス1〜5）
                    boolean isCritical = "BONUS".equals(rangeResult) || result.isCritical;
                    double critMult = isCritical ? resolveCritMultiplier(player) : 1.0;

                    // CombatCondition によるダメージ倍率の適用
                    double conditionMult = calcConditionDamageMultiplier(state.getPlayerConditions());
                    int totalDamage = (int) (baseDamage * critMult * conditionMult);

                    String diceMsg = "(基礎ダイス:" + diceRoll + (masteryLevel > 0 ? " + 習熟追加" + masteryLevel + "d4" : "")
                            + " + 習熟固定:" + masteryFixedBonus + " + ステ修正:" + scalingStatVal + ")";

                    // ダメージ適用パイプライン（固定軽減 → 防御半減 → 割合カット → 耐性Trait → SP/HP適用 → ログ出力 → 被弾覚醒）
                    dmgResult = applyAttackDamageToEnemy(
                            enemy, totalDamage, attackTags, isCritical, critMult, "", diceMsg);
                }

                // --- アビリティによる強制距離変更（原則：ダメージ → 距離変更 → 状態異常付与）---
                // 耐性で無効・吸収された場合（dmgResult == null）は forceDistanceOnMiss == true の技のみ適用
                if (ability.getForceDistanceTo() != null
                        && (dmgResult != null || Boolean.TRUE.equals(ability.getForceDistanceOnMiss()))) {
                    if (!applyPlayerForceDistance(ability.getForceDistanceTo(), enemy, ability)) {
                        return false;
                    }
                }

                // 状態異常付与パイプライン（アビリティ＋使用武器）
                applyAbilityConditionsToEnemy(enemy, ability, dmgResult, weapon, false);

            } else {
                ui.print("　→ 攻撃はかわされた！");
                // サブウィンドウのログに要約を追記
                if (ui instanceof JavaFXUI) {
                    ((JavaFXUI) ui).appendBattleLog("攻撃がかわされた！");
                }

                // 攻撃回避時でも forceDistanceOnMiss == true なら指定距離へ移動する
                if (ability.getForceDistanceTo() != null && Boolean.TRUE.equals(ability.getForceDistanceOnMiss())) {
                    if (!applyPlayerForceDistance(ability.getForceDistanceTo(), enemy, ability)) {
                        return false;
                    }
                }
            }

            // --- DUAL_WIELD（二刀流）処理 ---
            // 主攻撃の命中・ミスに関わらず、オフハンドは独立して命中判定を行う
            // （アビリティで明示的に許可されている場合のみオフハンド追撃を行う）
            if (Boolean.TRUE.equals(ability.getTriggerOffHandAttack())) {
                processOffHandAttack(enemy, ability, baseRules);
            }
        }
        return false;
    }

    /**
     * プレイヤー側アビリティの forceDistanceTo による強制距離変更を適用する。
     * <ul>
     * <li>対象距離を 0〜4 にクランプする。</li>
     * <li>現在距離と変化がない場合は距離変更およびログ出力をスキップする。</li>
     * <li>距離 0 から 1 以上へ変化し、かつ triggerOpportunityAttack が true の場合は敵の機会攻撃を判定する。</li>
     * <li>移動専用技（check == null）と攻撃技（check != null）でログ形式を分岐する。</li>
     * </ul>
     *
     * @return 手番継続可否（true = 継続、false = 機会攻撃によりプレイヤーHPが0以下になり中断）
     */
    private boolean applyPlayerForceDistance(int targetDistance, EnemyData enemy, AbilityData ability) {
        int oldDistance = state.getDistance();
        int forced = Math.max(BattleMove.MIN_DISTANCE, Math.min(BattleMove.MAX_DISTANCE, targetDistance));
        if (forced == oldDistance) {
            return true;
        }
        if (oldDistance == 0 && forced > 0 && ability != null
                && Boolean.TRUE.equals(ability.getTriggerOpportunityAttack())) {
            if (!checkAndExecuteEnemyOpportunityAttack(enemy)) {
                return false;
            }
        }
        state.setDistance(forced);
        boolean isSelfMoveOnly = (ability != null && ability.getCheck() == null);
        if (isSelfMoveOnly) {
            ui.print("　→ 距離が " + forced + " になった！");
        } else if (forced < oldDistance) {
            ui.print("　→ 急接近！ 距離が " + forced + " に変化した。");
        } else {
            ui.print("　→ 吹き飛ばし！ 距離が " + forced + " に変化した。");
        }
        return true;
    }

    /**
     * DUAL_WIELD（二刀流）パッシブが存在する場合、予備スロット0の武器（オフハンド）で追加攻撃を行う。
     * - オフハンド武器が dagger または offhand タグを持つ場合：ペナルティなし
     * - それ以外：命中率 offHandHitPenalty（デフォルト-20%）、ダメージ
     * offHandDamageMultiplier（デフォルト0.5倍）
     * - オフハンド武器のcombatStatsボーナスは適用しない（仕様）
     */
    private void processOffHandAttack(EnemyData enemy, AbilityData ability, CombatBaseRules baseRules) {
        // 二刀流特徴（Trait）を探す
        final TraitData dualWield = getActivePlayerTraits().stream()
                .filter(t -> t != null && "SYSTEMIC".equals(t.getType()) && "DUAL_WIELD".equals(t.getSystemicEffect()))
                .findFirst()
                .orElse(null);
        if (dualWield == null)
            return; // 二刀流特徴なし → スキップ

        // 予備スロット0をオフハンド武器として取得
        java.util.List<String> reserves = player.getReserveEquipments();
        if (reserves == null || reserves.isEmpty()) {
            return; // 予備武器なし → スキップ
        }
        String offHandId = reserves.get(0);
        Item offHandWeapon = ItemRegistry.getItemById(offHandId);
        if (offHandWeapon == null || offHandWeapon.getDamageDice() == null) {
            return; // 予備スロットが空か武器でない → スキップ
        }

        ui.print("　【二刀流】オフハンドで追加攻撃！（［" + offHandWeapon.getName() + "］）");

        // ペナルティ免除条件の判定：offHandFreeTagConditionsのいずれかのタグを持つか
        boolean penaltyFree = false;
        if (offHandWeapon.getTags() != null && dualWield.getOffHandFreeTagConditions() != null) {
            penaltyFree = offHandWeapon.getTags().stream()
                    .anyMatch(tag -> dualWield.getOffHandFreeTagConditions().contains(tag));
        }

        // 命中判定（ペナルティ考慮）
        int atkStat = getCombatStat(player, ability.getCheck().getAttackerStat());
        String defStatName = ability.getCheck().getDefenderStat();
        int defStat = (defStatName != null && !defStatName.isEmpty()) ? getEnemyCombatStat(enemy, defStatName) : 0;

        // ペナルティ: 命中ベース値をoffHandHitPenalty分だけ補正してcheckHitを呼ぶ
        // overrideBaseChanceを使ってペナルティを適用する
        int baseChanceOverride = baseRules.getAccuracy().getBaseChance()
                + (penaltyFree ? 0 : dualWield.getOffHandHitPenalty());
        HitResult offResult = checkHit(atkStat, defStat, baseChanceOverride, state.isEnemyDefending(),
                state.getPlayerConditions(), state.getEnemyConditions(), getActivePlayerTraits(),
                getActiveEnemyTraits());

        if (offResult.isHit) {
            // ダメージ計算（オフハンド武器ダイス使用、マスタリー・ステ補正は計算する）
            String offDice = offHandWeapon.getDamageDice();
            int offRoll = DiceRoller.roll(offDice);
            int offMastery = calculateMasteryLevel(offHandWeapon.getTags());
            int offMasteryDice = calculateMasteryDice(offMastery);
            int offMasteryFixed = calculateMasteryFixedBonus(offMastery);
            // ステータス加算計算（アビリティscalings＞オフハンド武器自身の指定＞might×0.5）
            int offScaling = calcWeaponScaling(ability, offHandWeapon);
            int offBase = offRoll + offMasteryDice + offMasteryFixed + offScaling;

            // ダメージ倍率の適用（ペナルティなしなら1.0、ありなら offHandDamageMultiplier）
            double offPenaltyMult = penaltyFree ? 1.0 : dualWield.getOffHandDamageMultiplier();
            boolean isCritical = offResult.isCritical;
            double critMult = isCritical ? resolveCritMultiplier(player) : 1.0;
            double conditionMult = calcConditionDamageMultiplier(state.getPlayerConditions());
            int offDamage = (int) (offBase * offPenaltyMult * critMult * conditionMult);

            // 攻撃属性タグ（オフハンド武器のタグ + アビリティのタグ）
            java.util.List<String> offTags = new java.util.ArrayList<>();
            if (offHandWeapon.getTags() != null)
                offTags.addAll(offHandWeapon.getTags());
            if (ability.getTags() != null)
                offTags.addAll(ability.getTags());

            String penaltyMsg = penaltyFree ? "（ペナルティなし）"
                    : "（命中" + dualWield.getOffHandHitPenalty() + "%・ダメージ×" + dualWield.getOffHandDamageMultiplier()
                            + "）";

            // ダメージ適用パイプライン（固定軽減 → 防御半減 → 割合カット → 耐性Trait → SP/HP適用 → ログ出力 → 被弾覚醒）
            DamageResult dmgResult = applyAttackDamageToEnemy(
                    enemy, offDamage, offTags, isCritical, critMult, "", penaltyMsg);

            // 状態異常付与パイプライン（強撃等の付与チャンス・オフハンド武器の付与効果をオフハンドでも実行）
            applyAbilityConditionsToEnemy(enemy, ability, dmgResult, offHandWeapon, true);
        } else {
            ui.print("　→ オフハンド攻撃は外れた！");
        }
    }

    private int calculateMasteryLevel(java.util.List<String> tags) {
        int masteryLevel = 0;
        if (tags != null) {
            for (TraitData trait : getActivePlayerTraits()) {
                if (trait != null && "MASTERY".equals(trait.getType())) {
                    boolean match = false;

                    // targetTags（OR条件）のチェック
                    if (trait.getTargetTags() != null && !trait.getTargetTags().isEmpty()) {
                        match = tags.stream().anyMatch(tag -> trait.getTargetTags().contains(tag));
                    }

                    // requiredTags（AND条件）のチェック
                    if (trait.getRequiredTags() != null && !trait.getRequiredTags().isEmpty()) {
                        boolean allMatch = trait.getRequiredTags().stream().allMatch(tag -> tags.contains(tag));
                        if (trait.getTargetTags() != null && !trait.getTargetTags().isEmpty()) {
                            match = match && allMatch; // 両方設定されている場合は両方満たす
                        } else {
                            match = allMatch; // requiredTagsのみ設定されている場合
                        }
                    }

                    if (match) {
                        masteryLevel += trait.getLevel();
                    }
                }
            }
        }
        return Math.min(10, masteryLevel);
    }

    private int calculateMasteryDice(int masteryLevel) {
        int sum = 0;
        for (int i = 0; i < masteryLevel; i++) {
            sum += DiceRoller.roll("1d4");
        }
        return sum;
    }

    private int calculateMasteryFixedBonus(int masteryLevel) {
        if (masteryLevel <= 0)
            return 0;
        return (masteryLevel - 1) * (masteryLevel + 2) / 2;
    }

    /**
     * 射程判定のフォールバックチェーン（Ability is King の実装）。
     * 優先順：アビリティ rangeOverride > アビリティ rangeType
     * > 武器 rangeOverride > 武器 rangeType > デフォルト "melee"
     *
     * アビリティに rangeType を指定しない（null）技は、武器の射程をそのまま引き継ぐ。
     * 武器も未装備なら最終フォールバック "melee" で素手扱い（1d4+0+強靭*0.5）となる。
     */
    private String resolveRangeResult(CombatBaseRules rules, AbilityData ability,
            Item weapon, StanceData stance, int distance) {
        String distKey = String.valueOf(distance);

        // 1. アビリティの rangeOverride が存在する距離なら最優先
        if (ability.getRangeOverride() != null) {
            String custom = ability.getRangeOverride().get(distKey);
            if (custom != null)
                return custom;
        }
        // 2. アビリティの rangeType が明示されていればそれを使用
        if (ability.getRangeType() != null && !ability.getRangeType().isEmpty()) {
            // "self" は距離に関わらず常にHIT（バフ・SP回復などの自己対象アビリティ用）
            if ("self".equals(ability.getRangeType())) {
                return "HIT";
            }
            return rules.getRangeResult(ability.getRangeType(), distance);
        }
        // 3. 武器の rangeOverride が存在する距離なら使用
        if (weapon != null && weapon.getRangeOverride() != null) {
            String custom = weapon.getRangeOverride().get(distKey);
            if (custom != null)
                return custom;
        }
        // 4. 武器の rangeType を使用
        if (weapon != null && weapon.getRangeType() != null && !weapon.getRangeType().isEmpty()) {
            return rules.getRangeResult(weapon.getRangeType(), distance);
        }
        // 5. 最終フォールバック（素手 = 近接扱い）
        return rules.getRangeResult("melee", distance);
    }

    /**
     * AUTO_WEAPON_SWITCH パッシブが有効な場合、予備スロット0の武器を返す。
     * - メイン武器がMISSになる距離で発動。
     * - 装備の入れ替えは行わず、攻撃解決のみ予備武器で行う。
     * - パッシブがない・予備武器がない場合は null を返す。
     */
    private Item resolveAutoWeaponSwitch(Item mainWeapon) {
        // AUTO_WEAPON_SWITCH特徴（Trait）を確認
        boolean hasTrait = getActivePlayerTraits().stream()
                .anyMatch(t -> t != null
                        && "SYSTEMIC".equals(t.getType())
                        && "AUTO_WEAPON_SWITCH".equals(t.getSystemicEffect()));
        if (!hasTrait)
            return null;

        // 予備スロット0の武器を取得
        java.util.List<String> reserves = player.getReserveEquipments();
        if (reserves == null || reserves.isEmpty())
            return null;
        String reserveId = reserves.get(0);
        Item reserveWeapon = ItemRegistry.getItemById(reserveId);
        if (reserveWeapon == null || reserveWeapon.getDamageDice() == null)
            return null;

        return reserveWeapon;
    }

    private double resolveCritMultiplier(Player p) {
        CombatBaseRules rules = CombatDataLoader.getBaseRules();
        double base = rules.getDamage().getCritMultiplier(); // デフォルト 1.5
        // CRIT_MULTIPLIER型特徴が存在する場合、最大値で上書き
        double override = getActivePlayerTraits().stream()
                .filter(trait -> trait != null
                        && "CRIT_MULTIPLIER".equals(trait.getType())
                        && trait.getCritMultiplier() > 0)
                .mapToDouble(TraitData::getCritMultiplier)
                .max()
                .orElse(base);
        return override;
    }

    /**
     * プレイヤーの攻撃ダメージに加算するステータス補正を算出する（主攻撃・オフハンド・機会攻撃で共通）。
     * 優先順：アビリティの scalings ＞ 武器の weaponScalingStat / weaponStatScaling ＞ might × 0.5
     *
     * @param ability 攻撃に使うアビリティ
     * @param weapon  スケーリング参照元の武器（null可。nullなら might × 0.5）
     */
    private int calcWeaponScaling(AbilityData ability, Item weapon) {
        java.util.Map<String, Double> scalings = ability.getCheck().getScalings();
        if (scalings != null && !scalings.isEmpty()) {
            // アビリティに scalings が指定されている場合: 複合スケーリング計算
            int total = 0;
            for (java.util.Map.Entry<String, Double> entry : scalings.entrySet()) {
                total += (int) (getCombatStat(player, entry.getKey()) * entry.getValue());
            }
            return total;
        }
        // アビリティに scalings がない場合: 武器のスケーリング設定にフォールバック
        String fallbackStat = (weapon != null && weapon.getWeaponScalingStat() != null
                && !weapon.getWeaponScalingStat().isEmpty())
                        ? weapon.getWeaponScalingStat()
                        : "might";
        double fallbackScale = (weapon != null && weapon.getWeaponStatScaling() != null)
                ? weapon.getWeaponStatScaling()
                : 0.5;
        return (int) (getCombatStat(player, fallbackStat) * fallbackScale);
    }

    private int getCombatStat(Player p, String statName) {
        if (p == null || statName == null || statName.isEmpty())
            return 0;

        var stats = p.getCombatStats();
        int base = stats == null ? 0 : switch (statName.toLowerCase()) {
            case "might" -> stats.might();
            case "insight" -> stats.insight();
            case "finesse" -> stats.finesse();
            case "presence" -> stats.presence();
            case "sensuality" -> stats.sensuality();
            default -> 0;
        };
        int condBonus = (state != null) ? calcConditionStatBonus(state.getPlayerConditions(), statName) : 0;
        return Math.max(0, base + condBonus);
    }

    private int getEnemyCombatStat(EnemyData enemy, String statName) {
        if (enemy == null || statName == null || statName.isEmpty())
            return 0;
        int base = enemy.getStatByName(statName);
        int condBonus = (state != null) ? calcConditionStatBonus(state.getEnemyConditions(), statName) : 0;
        return Math.max(0, base + condBonus);
    }

    // 敵のターン処理
    private void processEnemyTurn(EnemyData enemy) {
        // --- preventAction チェック（敵）---
        String preventActionCondName = getPreventActionConditionName(state.getEnemyConditions());
        if (preventActionCondName != null) {
            ui.print("　［" + preventActionCondName + "］" + enemy.getName() + "は行動できない！");
            return;
        }

        // --- 相手のスタンスによる特殊トリガー（対抗呪文など）の判定枠 ---
        String pStanceStr = state.getCurrentPlayerStance();
        // TODO: ここで特注の割り込み処理（魔法の無効化など）を記述する予定

        CombatBaseRules baseRules = CombatDataLoader.getBaseRules();

        // --- 1. ムーブの実行 ---
        boolean enemyCanMove = true;
        String enemyPreventMoveCondName = getPreventMovementConditionName(state.getEnemyConditions());
        if (enemyPreventMoveCondName != null) {
            if (!"stationary".equalsIgnoreCase(enemy.getAiType())) {
                ui.print("　［" + enemyPreventMoveCondName + "］足が動かず、移動できない！");
            }
            enemyCanMove = false;
        }

        // --- movement_hindrance チェック（敵）---
        if (enemyCanMove) {
            int enemyMovHindrance = getMaxConditionIntensity(state.getEnemyConditions(), "movement_hindrance");
            if (enemyMovHindrance > 0) {
                if (random.nextInt(100) + 1 <= enemyMovHindrance) {
                    ui.print("　［移動阻害］足を取られ、移動できなかった！");
                    enemyCanMove = false;
                }
            }
        }

        if (enemyCanMove) {
            if ("predator".equalsIgnoreCase(enemy.getAiType())) {
                // Predator: 可能なら前進する
                if (state.getDistance() > 0) {
                    state.setDistance(state.getDistance() - 1);
                    ui.print("　" + enemy.getName() + " は詰め寄ってきた。（現在距離: " + state.getDistance() + "）");
                }
            } else if ("coward".equalsIgnoreCase(enemy.getAiType())) {
                // Coward: 可能なら後退して距離を取る
                if (state.getDistance() < 4) {
                    if (state.getDistance() == 0
                            && getPreventActionConditionName(state.getPlayerConditions()) == null
                            && getActivePlayerTraits().stream().anyMatch(t -> t != null
                                    && "SYSTEMIC".equals(t.getType()) && "VIGILANCE".equals(t.getSystemicEffect()))) {
                        String pName = (player.getName() != null && !player.getName().isEmpty()) ? player.getName()
                                : "冒険者";
                        ui.print("　" + pName + " は " + enemy.getName() + " が離れる隙を見逃さなかった！（警戒心による機会攻撃）");
                        executePlayerOpportunityAttack(enemy);
                    }
                    if (enemy.getHp() <= 0) {
                        return;
                    }
                    state.setDistance(state.getDistance() + 1);
                    ui.print("　" + enemy.getName() + " はじりじりと後退して距離を取った。（現在距離: " + state.getDistance() + "）");
                }
            } else if ("midrange".equalsIgnoreCase(enemy.getAiType())) {
                // Midrange: 距離2を維持しようとする
                if (state.getDistance() > 2) {
                    state.setDistance(state.getDistance() - 1);
                    ui.print("　" + enemy.getName() + " は間合いを詰めてきた。（現在距離: " + state.getDistance() + "）");
                } else if (state.getDistance() < 2) {
                    if (state.getDistance() == 0
                            && getPreventActionConditionName(state.getPlayerConditions()) == null
                            && getActivePlayerTraits().stream().anyMatch(t -> t != null
                                    && "SYSTEMIC".equals(t.getType()) && "VIGILANCE".equals(t.getSystemicEffect()))) {
                        String pName = (player.getName() != null && !player.getName().isEmpty()) ? player.getName()
                                : "プレイヤー";
                        ui.print("　［機会攻撃］" + pName + "は離脱の隙を見逃さなかった！");
                        executePlayerOpportunityAttack(enemy);
                    }
                    if (enemy.getHp() <= 0) {
                        return;
                    }
                    state.setDistance(state.getDistance() + 1);
                    ui.print("　" + enemy.getName() + " は後退して間合いを取った。（現在距離: " + state.getDistance() + "）");
                }
            } else if ("stationary".equalsIgnoreCase(enemy.getAiType())) {
                // Stationary: 一切移動しない（固定砲台、壁、城門など）
                // 移動メッセージも出さず、距離の変化も起こさない
            }
        }

        // --- 2. ルール評価とアクション決定 ---
        EnemyData.AIActionChoice selectedChoice = null;
        String selectedAbilityId = null;
        EnemyData.AIActionRule matchedRule = null;

        if (enemy.getActionRules() != null) {
            for (EnemyData.AIActionRule rule : enemy.getActionRules()) {
                // 使用回数チェック
                int usedCount = enemy.getRuleUsageCounts().getOrDefault(rule, 0);
                if (rule.getMaxUses() != -1 && usedCount >= rule.getMaxUses()) {
                    continue; // 回数上限に達している場合はスキップ
                }

                // 条件チェック（移動後の距離で判定）
                boolean conditionMet = evaluateEnemyCondition(rule.getCondition(), state.getDistance(), enemy, player);
                if (conditionMet) {
                    matchedRule = rule;
                    selectedChoice = selectAbilityFromRule(rule);
                    if (selectedChoice != null) {
                        selectedAbilityId = selectedChoice.getAbility();
                    }
                    break;
                }
            }
        }

        // --- 3. アクションの実行 ---
        // --- action_hindrance チェック（敵）---
        if (selectedAbilityId != null) {
            int enemyActHindrance = getMaxConditionIntensity(state.getEnemyConditions(), "action_hindrance");
            if (enemyActHindrance > 0 && random.nextInt(100) + 1 <= enemyActHindrance) {
                ui.print("　［行動阻害］体の自由が利かず、行動できなかった！");
                return; // 行動キャンセル（maxUses消費なし）
            }
        }
        if (selectedAbilityId != null) {
            if ("flee".equalsIgnoreCase(selectedAbilityId)) {
                // 回数カウントアップ
                enemy.getRuleUsageCounts().put(matchedRule, enemy.getRuleUsageCounts().getOrDefault(matchedRule, 0) + 1);
                // 特殊行動: 逃走 (現状メッセージのみ)
                ui.print("　" + enemy.getName() + " は逃げ出した！");
                enemy.setHp(0); // とりあえず倒した扱いにして戦闘終了させる
            } else {
                AbilityData ability = CombatDataLoader.getAbility(selectedAbilityId);
                if (ability == null) {
                    ui.print("【エラー】敵のアビリティデータが見つかりません: " + selectedAbilityId);
                    return;
                }
                String nameOverride = (selectedChoice != null) ? selectedChoice.getNameOverride() : null;
                String abilityName = (nameOverride != null && !nameOverride.isEmpty()) ? nameOverride : ability.getName();

                // --- disabledTags（沈黙等）チェック（敵：maxUses消費前）---
                String disabledCondName = getDisabledTagConditionName(state.getEnemyConditions(), ability.getTags());
                if (disabledCondName != null) {
                    ui.print("　［" + disabledCondName + "］" + enemy.getName() + "は［" + abilityName + "］を発動できなかった！");
                    return; // 行動不発（maxUses消費なし）
                }

                // 回数カウントアップ
                enemy.getRuleUsageCounts().put(matchedRule, enemy.getRuleUsageCounts().getOrDefault(matchedRule, 0) + 1);

                java.util.List<String> description = (selectedChoice != null) ? selectedChoice.getDescription() : null;
                executeEnemyAttack(enemy, ability, baseRules, nameOverride, description);
            }
        } else {
            ui.print("　" + enemy.getName() + " は様子をうかがっている……。（行動できる技がない）");
        }
    }

    // 条件評価ヘルパーメソッド
    private boolean evaluateEnemyCondition(String conditionStr, int currentDistance, EnemyData enemy, Player player) {
        if (conditionStr == null || conditionStr.isEmpty() || "ALWAYS".equalsIgnoreCase(conditionStr)) {
            return true;
        }
        if (conditionStr.startsWith("DISTANCE_>=_")) {
            int val = Integer.parseInt(conditionStr.substring(12));
            return currentDistance >= val;
        }
        if (conditionStr.startsWith("DISTANCE_<=_")) {
            int val = Integer.parseInt(conditionStr.substring(12));
            return currentDistance <= val;
        }
        return false;
    }

    // 重み付け抽選ヘルパーメソッド
    private EnemyData.AIActionChoice selectAbilityFromRule(EnemyData.AIActionRule rule) {
        if (rule.getActions() == null || rule.getActions().isEmpty())
            return null;
        int totalWeight = 0;
        for (EnemyData.AIActionChoice choice : rule.getActions()) {
            totalWeight += choice.getWeight();
        }
        if (totalWeight <= 0)
            return rule.getActions().get(0);

        int r = random.nextInt(totalWeight);
        int current = 0;
        for (EnemyData.AIActionChoice choice : rule.getActions()) {
            current += choice.getWeight();
            if (r < current) {
                return choice;
            }
        }
        return rule.getActions().get(0); // フォールバック
    }

    private void executeEnemyAttack(EnemyData enemy, AbilityData ability, CombatBaseRules baseRules,
            String nameOverride, java.util.List<String> description) {
        String abilityName = (nameOverride != null && !nameOverride.isEmpty()) ? nameOverride : ability.getName();

        // idle(非戦闘)タグを持つ行動なら、様子を見る等のテキストを出して終了
        if (ability.getTags() != null && ability.getTags().contains("idle")) {
            ui.print("　" + enemy.getName() + " は " + abilityName + "。");
            return;
        }

        if ("self".equals(ability.getRangeType())) {
            ui.print("　" + enemy.getName() + "の［" + abilityName + "］！");
        } else {
            ui.print("　" + enemy.getName() + "の攻撃！［" + abilityName + "］");
        }

        if (description != null && !description.isEmpty()) {
            for (String line : description) {
                String replacedLine = com.kh.tbrr.utils.TextReplacer.replace(line, player);
                ui.print("　" + replacedLine);
            }
        }

        int distance = state.getDistance();
        String rangeResult = resolveRangeResult(baseRules, ability, null, null, distance);

        if ("MISS".equals(rangeResult)) {
            ui.print("　→ ミス！距離が適していない！");
            return;
        }

        // --- 自己対象 CombatCondition 付与処理（敵のself系アビリティ）---
        if ("self".equals(ability.getRangeType()) && ability.getApplyCombatConditions() != null) {
            for (var app : ability.getApplyCombatConditions()) {
                int r = random.nextInt(100) + 1;
                if (r <= app.getChance()) {
                    applyCondition(state.getEnemyConditions(), app.getConditionId(),
                            app.getIntensity(), app.getDuration());
                    CombatConditionData cData = CombatConditionRegistry.getConditionById(app.getConditionId());
                    if (cData != null) {
                        ui.print("　→ " + enemy.getName() + "は［" + cData.getName() + "］状態になった！");
                    }
                }
            }
        }

        if (ability.getCheck() == null) {
            return;
        }

        // 命中判定
        String atkStatName = ability.getCheck().getAttackerStat();
        if (atkStatName == null || atkStatName.isEmpty())
            atkStatName = "finesse";
        int atkStatVal = getEnemyCombatStat(enemy, atkStatName);

        String defStatName = ability.getCheck().getDefenderStat();
        if (defStatName == null || defStatName.isEmpty())
            defStatName = "finesse";
        int defStatVal = getCombatStat(player, defStatName);

        Integer overrideChance = ability.getCheck().getBaseChance();
        HitResult result = checkHit(atkStatVal, defStatVal, overrideChance, state.isPlayerDefending(),
                state.getEnemyConditions(), state.getPlayerConditions(), getActiveEnemyTraits(),
                getActivePlayerTraits());

        if (result.isHit) {
            java.util.List<String> atkTags = ability.getTags() != null
                    ? new java.util.ArrayList<>(ability.getTags())
                    : new java.util.ArrayList<>();
            String playerName = player.getName() != null ? player.getName() : "プレイヤー";
            String rawDice = ability.getCheck().getDamageDice();
            boolean isNoDamageAbility = "0".equals(rawDice) || "NONE".equalsIgnoreCase(rawDice);
            DamageResult dmgResult = null;

            if (isNoDamageAbility) {
                // ダメージなしのデバフ専用技：ダメージ計算・ダメージログ出力をスキップし、耐性（無効・吸収）のみ判定
                DamageModifierResult modResult = resolveAttackDamageModifier(
                        getActivePlayerTraits(), atkTags, 0);
                if (modResult.isAbsorb || modResult.isImmune) {
                    String modifierMsg = modResult.modifierName != null ? "（" + modResult.modifierName + "）" : "";
                    ui.print("　→ " + playerName + "には効果がなかった！" + modifierMsg);
                } else {
                    dmgResult = new DamageResult(0, 0);
                }
            } else {
                String dice = rawDice;
                if (dice == null || dice.isEmpty() || "WEAPON".equalsIgnoreCase(dice)) {
                    dice = "1d4"; // 敵のデフォルト
                }
                int diceRoll = DiceRoller.roll(dice);

                // ステータス加算計算（複合スケーリング対応）
                int scalingStatVal = 0;
                java.util.Map<String, Double> scalings = ability.getCheck().getScalings();
                if (scalings != null && !scalings.isEmpty()) {
                    for (java.util.Map.Entry<String, Double> entry : scalings.entrySet()) {
                        scalingStatVal += (int) (getEnemyCombatStat(enemy, entry.getKey()) * entry.getValue());
                    }
                } else {
                    scalingStatVal = (int) (getEnemyCombatStat(enemy, "might") * 0.5);
                }
                int baseDamage = diceRoll + scalingStatVal;

                boolean isCritical = "BONUS".equals(rangeResult) || result.isCritical;
                double critMult = isCritical ? baseRules.getDamage().getCritMultiplier() : 1.0;

                // 1. 基礎ダメージ（与ダメ倍率込）
                double conditionMult = calcConditionDamageMultiplier(state.getEnemyConditions());
                int totalDamage = (int) (baseDamage * critMult * conditionMult);

                // 2. 固定値軽減（アクセサリDR + 防御側Trait DR + 防御側Condition DR）
                int reduction = 0;
                if (player.getEquippedAccessories() != null) {
                    for (String accId : player.getEquippedAccessories()) {
                        Item acc = ItemRegistry.getItemById(accId);
                        if (acc != null) {
                            reduction += acc.getDamageReduction();
                        }
                    }
                }
                for (com.kh.tbrr.data.models.TraitData t : getActivePlayerTraits()) {
                    if (t != null) {
                        reduction += t.getDamageReduction();
                    }
                }
                reduction += calcConditionDamageReduction(state.getPlayerConditions());
                totalDamage = Math.max(0, totalDamage - reduction);

                // 3. 防御半減
                if (state.isPlayerDefending()) {
                    totalDamage /= 2;
                }

                // 4. 割合カット（鉄壁等の damageTakenCutPercent）
                int cutPercent = calcConditionDamageTakenCutPercent(state.getPlayerConditions());
                if (cutPercent > 0) {
                    totalDamage = (int) (totalDamage * (1.0 - Math.min(100, cutPercent) * 0.01));
                }

                // 5. 耐性判定（DAMAGE_MODIFIER型Traitによるダメージ補正）
                DamageModifierResult modResult = resolveAttackDamageModifier(
                        getActivePlayerTraits(), atkTags, totalDamage);

                String reduceMsg = reduction > 0 ? "（" + reduction + " 軽減）" : "";
                String lead = isCritical ? "　→ クリティカル！ " : "　→ ";

                if (modResult.isAbsorb) {
                    // 吸収：HPダメージなし、プレイヤーSPを増加
                    int newSp = Math.min(com.kh.tbrr.data.models.Player.SP_MAX,
                            player.getCurrentSp() + modResult.finalDamage);
                    player.setCurrentSp(newSp);
                    ui.print("　→ " + playerName + "は攻撃を吸収した！（SP " + modResult.finalDamage + " 回復）" + reduceMsg);
                    if (ui instanceof JavaFXUI) {
                        ((JavaFXUI) ui).appendBattleLog(
                                enemy.getName() + "の攻撃！" + playerName + "が" + modResult.finalDamage + "ダメージ吸収！SP回復"
                                        + (isCritical ? "［クリティカル］" : ""));
                    }
                    ui.printPlayerStatus(player);
                } else {
                    // 6. 通常ダメージ処理（SP→HPの順）
                    boolean isPenetrating = false;
                    DamageResult applied = player.applyBattleDamage(modResult.finalDamage, isPenetrating);
                    int hpDamage = applied.actualHpDamage();
                    int spAbsorbed = applied.actualSpDamage();

                    String modifierMsg = modResult.modifierName != null ? "（" + modResult.modifierName + "）" : "";
                    String spMsg = "";
                    if (spAbsorbed > 0 && hpDamage > 0) {
                        spMsg = "（SP " + spAbsorbed + " 破壊 / HP " + hpDamage + "）";
                    } else if (spAbsorbed > 0 && hpDamage == 0) {
                        spMsg = "（SPで防護）";
                    }
                    ui.print(
                            lead + playerName + "に " + modResult.finalDamage + " のダメージ！" + modifierMsg + spMsg + reduceMsg);
                    // サブウィンドウのログに要約を追記
                    if (ui instanceof JavaFXUI) {
                        String logSummary = enemy.getName() + "の攻撃！" + modResult.finalDamage + "ダメージ"
                                + (isCritical ? "［クリティカル］" : "")
                                + (modResult.modifierName != null ? "［" + modResult.modifierName + "］" : "")
                                + (spAbsorbed > 0 ? "（SP " + spAbsorbed + " 破壊 / HP " + hpDamage + "）" : "");
                        ((JavaFXUI) ui).appendBattleLog(logSummary);
                    }
                    ui.printPlayerStatus(player); // 右パネルのHP/AP表示を更新

                    // 実ダメージ発生時の睡眠等解除（その攻撃自身の追加効果付与より前）
                    checkAndWakeOnDamage(state.getPlayerConditions(), playerName, applied);

                    if (!modResult.isImmune) {
                        dmgResult = applied;
                    }
                }
            }

            // --- 敵アビリティによる CombatCondition 付与（SP防壁判定を含む共通処理） ---
            // 吸収・無効の場合（dmgResult == null）は共通メソッド内でデバフも発生させない
            applyCombatConditions(
                    state.getPlayerConditions(),
                    playerName,
                    ability.getApplyCombatConditions(),
                    dmgResult,
                    player.getCurrentSp());
        } else {
            String playerName = player.getName() != null ? player.getName() : "プレイヤー";
            ui.print("　→ " + playerName + "は攻撃をかわした！");
            // サブウィンドウのログに要約を追記
            if (ui instanceof JavaFXUI) {
                ((JavaFXUI) ui).appendBattleLog(enemy.getName() + "の攻撃を回避！");
            }
        }
    }

    private void executePlayerOpportunityAttack(EnemyData enemy) {
        CombatBaseRules baseRules = CombatDataLoader.getBaseRules();
        AbilityData ability = CombatDataLoader.getAbility("basic_attack");
        if (ability == null)
            return;
        Item weapon = null;
        String mainWeaponId = player.getEquippedMainWeapon();
        if (mainWeaponId != null) {
            weapon = ItemRegistry.getItemById(mainWeaponId);
        }

        String atkStatName = ability.getCheck().getAttackerStat();
        if (atkStatName == null || atkStatName.isEmpty())
            atkStatName = "finesse";
        int atkStatVal = getCombatStat(player, atkStatName);

        String defStatName = ability.getCheck().getDefenderStat();
        if (defStatName == null || defStatName.isEmpty())
            defStatName = "finesse";
        int defStatVal = getEnemyCombatStat(enemy, defStatName);

        HitResult result = checkHit(atkStatVal, defStatVal, ability.getCheck().getBaseChance(),
                state.isEnemyDefending(),
                state.getPlayerConditions(), state.getEnemyConditions(), getActivePlayerTraits(),
                getActiveEnemyTraits());

        if (result.isHit) {
            String dice = ability.getCheck().getDamageDice();
            if (dice == null || dice.isEmpty() || "WEAPON".equalsIgnoreCase(dice)) {
                dice = "1d4";
                if (weapon != null && weapon.getDamageDice() != null && !weapon.getDamageDice().isEmpty()) {
                    dice = weapon.getDamageDice();
                }
            }
            int diceRoll = DiceRoller.roll(dice);

            // アビリティのタグと武器のタグを合算
            java.util.List<String> tagsForMastery = new java.util.ArrayList<>();
            if (ability.getTags() != null) {
                tagsForMastery.addAll(ability.getTags());
            }
            if (weapon != null && weapon.getTags() != null) {
                tagsForMastery.addAll(weapon.getTags());
            }
            int masteryLevel = calculateMasteryLevel(tagsForMastery);

            int masteryDiceSum = calculateMasteryDice(masteryLevel);
            int masteryFixedBonus = calculateMasteryFixedBonus(masteryLevel);

            // ステータス加算計算（アビリティscalings＞主武器の指定＞might×0.5）
            int scalingStatVal = calcWeaponScaling(ability, weapon);

            int baseDamage = diceRoll + masteryDiceSum + masteryFixedBonus + scalingStatVal;
            boolean isCritical = result.isCritical;
            double critMult = isCritical ? resolveCritMultiplier(player) : 1.0;
            double conditionMult = calcConditionDamageMultiplier(state.getPlayerConditions());
            int totalDamage = (int) (baseDamage * critMult * conditionMult);

            // ダメージ適用パイプライン（固定軽減 → 防御半減 → 割合カット → 耐性Trait → SP/HP適用 → ログ出力 → 被弾覚醒）
            DamageResult dmgResult = applyAttackDamageToEnemy(
                    enemy, totalDamage, tagsForMastery, isCritical, critMult, "", "");

            // 状態異常付与パイプライン（アビリティ＋主武器）
            applyAbilityConditionsToEnemy(enemy, ability, dmgResult, weapon, false);

            processOffHandAttack(enemy, ability, baseRules);
        } else {
            ui.print("　→ 機会攻撃はかわされた！");
        }
    }

    // NOTE: 敵の機会攻撃は現在アビリティや攻撃タグを持たず、実質的に無属性攻撃として直接ダメージ計算されている。
    // 将来的にプレイヤーと同様のアビリティパイプラインに揃える予定。
    private void executeEnemyOpportunityAttack(Player p) {
        CombatBaseRules baseRules = CombatDataLoader.getBaseRules();
        HitResult result = checkHit(getEnemyCombatStat(state.getCurrentEnemy(), "finesse"),
                getCombatStat(p, "finesse"), null,
                state.isPlayerDefending(), state.getEnemyConditions(), state.getPlayerConditions(),
                getActiveEnemyTraits(), getActivePlayerTraits());

        if (result.isHit) {
            int diceRoll = DiceRoller.roll("1d4");
            int scalingStatVal = (int) (getEnemyCombatStat(state.getCurrentEnemy(), "might")
                    * baseRules.getGlobalStatScaling());
            double conditionMult = calcConditionDamageMultiplier(state.getEnemyConditions());
            int totalDamage = (int) ((diceRoll + scalingStatVal)
                    * (result.isCritical ? baseRules.getDamage().getCritMultiplier() : 1.0) * conditionMult);

            // 2. 固定値軽減（アクセサリDR + 防御側Trait DR + 防御側Condition DR）
            int reduction = 0;
            if (p.getEquippedAccessories() != null) {
                for (String accId : p.getEquippedAccessories()) {
                    Item acc = ItemRegistry.getItemById(accId);
                    if (acc != null) {
                        reduction += acc.getDamageReduction();
                    }
                }
            }
            for (com.kh.tbrr.data.models.TraitData t : getActivePlayerTraits()) {
                if (t != null) {
                    reduction += t.getDamageReduction();
                }
            }
            reduction += calcConditionDamageReduction(state.getPlayerConditions());
            totalDamage = Math.max(0, totalDamage - reduction);

            // 3. 防御半減
            if (state.isPlayerDefending())
                totalDamage /= 2;

            // 4. 割合カット（鉄壁等の damageTakenCutPercent）
            int cutPercent = calcConditionDamageTakenCutPercent(state.getPlayerConditions());
            if (cutPercent > 0) {
                totalDamage = (int) (totalDamage * (1.0 - Math.min(100, cutPercent) * 0.01));
            }

            // 6. 敵機会攻撃のダメージ処理（SP→HPの順）
            boolean isPenetrating = false;
            DamageResult dmgResult = p.applyBattleDamage(totalDamage, isPenetrating);
            int hpDamage = dmgResult.actualHpDamage();
            int spAbsorbed = dmgResult.actualSpDamage();

            String reduceMsg = reduction > 0 ? "（" + reduction + " 軽減）" : "";
            String spMsg = "";
            if (spAbsorbed > 0 && hpDamage > 0) {
                spMsg = "（SP " + spAbsorbed + " 破壊 / HP " + hpDamage + "）";
            } else if (spAbsorbed > 0 && hpDamage == 0) {
                spMsg = "（SPで防護）";
            }
            String lead = result.isCritical ? "　→ クリティカル！ " : "　→ ";
            String playerName = p.getName() != null ? p.getName() : "プレイヤー";
            ui.print(lead + "機会攻撃命中！ " + playerName + "に " + totalDamage + " のダメージ！" + spMsg + reduceMsg);
            ui.printPlayerStatus(p);

            // 実ダメージ発生時の睡眠等解除
            checkAndWakeOnDamage(state.getPlayerConditions(), playerName, dmgResult);
        } else {
            ui.print("　→ 機会攻撃を回避した！");
        }
    }

    public static class HitChanceDetails {
        public int finalChance;
        public int statMod;
        public int traitMod;
        public int condMod;

        public HitChanceDetails(int finalChance, int statMod, int traitMod, int condMod) {
            this.finalChance = finalChance;
            this.statMod = statMod;
            this.traitMod = traitMod;
            this.condMod = condMod;
        }
    }

    public HitChanceDetails getSimulatedPlayerHitChance() {
        return getSimulatedPlayerHitChance(null);
    }

    public HitChanceDetails getSimulatedPlayerHitChance(String previewStanceName) {
        if (state == null || state.getCurrentEnemy() == null)
            return new HitChanceDetails(0, 0, 0, 0);

        int previewFinesse = getCombatStat(player, "finesse");
        java.util.List<com.kh.tbrr.data.models.TraitData> previewTraits = new java.util.ArrayList<>(
                getActivePlayerTraits());

        if (previewStanceName != null && !previewStanceName.isEmpty() && !previewStanceName.equals("なし")) {
            com.kh.tbrr.data.models.StanceData sd = com.kh.tbrr.data.CombatDataLoader
                    .getStanceByName(previewStanceName);
            if (sd != null && sd.getGrantedTraitIds() != null) {
                for (String traitId : sd.getGrantedTraitIds()) {
                    com.kh.tbrr.data.models.TraitData td = com.kh.tbrr.data.TraitRegistry.getTraitById(traitId);
                    if (td != null) {
                        if (td.getStatBonuses() != null) {
                            previewFinesse += td.getStatBonuses().getOrDefault("finesse", 0);
                        }
                        previewTraits.add(td);
                    }
                }
            }
        }
        previewFinesse = Math.max(0, previewFinesse);

        return calculateHitChanceDetails(previewFinesse, getEnemyCombatStat(state.getCurrentEnemy(), "finesse"), null,
                state.isEnemyDefending(), state.getPlayerConditions(), state.getEnemyConditions(), previewTraits,
                getActiveEnemyTraits());
    }

    public HitChanceDetails getSimulatedEnemyHitChance() {
        if (state == null || state.getCurrentEnemy() == null)
            return new HitChanceDetails(0, 0, 0, 0);
        return calculateHitChanceDetails(getEnemyCombatStat(state.getCurrentEnemy(), "finesse"),
                getCombatStat(player, "finesse"), null,
                state.isPlayerDefending(), state.getEnemyConditions(), state.getPlayerConditions(),
                getActiveEnemyTraits(),
                getActivePlayerTraits());
    }

    private HitChanceDetails calculateHitChanceDetails(int attackerStat, int defenderStat, Integer overrideBaseChance,
            boolean targetDefending,
            java.util.List<BattleState.ActiveCombatCondition> atkConds,
            java.util.List<BattleState.ActiveCombatCondition> defConds,
            java.util.List<com.kh.tbrr.data.models.TraitData> atkTraits,
            java.util.List<com.kh.tbrr.data.models.TraitData> defTraits) {

        if (atkTraits == null)
            atkTraits = java.util.Collections.emptyList();
        if (defTraits == null)
            defTraits = java.util.Collections.emptyList();

        CombatBaseRules rules = CombatDataLoader.getBaseRules();
        int base = overrideBaseChance != null ? overrideBaseChance : rules.getAccuracy().getBaseChance();
        int diff = attackerStat - defenderStat;

        int statMod = 0;
        for (var mod : rules.getAccuracy().getModifiers()) {
            int min = mod.getDiff().get(0);
            int max = mod.getDiff().get(1);
            if (diff >= min && diff <= max) {
                statMod = mod.getBonus();
                break;
            }
        }

        int condMod = 0;
        if (targetDefending) {
            condMod -= 20; // 防御アクション中は命中率自体を引き下げる
        }
        condMod += calcConditionAccuracyBonus(atkConds);
        condMod -= calcConditionAvoidanceBonus(defConds);

        int traitMod = 0;
        // 飛行判定
        // 被攻撃側のみが飛行を持っていて、攻撃側が飛行を持っていない場合のみ、回避+20（命中-20）
        boolean attackerHasFlying = atkTraits.stream()
                .anyMatch(t -> t != null && "SYSTEMIC".equals(t.getType()) && "FLYING".equals(t.getSystemicEffect()));
        boolean defenderHasFlying = defTraits.stream()
                .anyMatch(t -> t != null && "SYSTEMIC".equals(t.getType()) && "FLYING".equals(t.getSystemicEffect()));
        if (defenderHasFlying && !attackerHasFlying) {
            traitMod -= 20;
        }

        // 防御側のTraitによる回避ボーナス（命中率減算）
        for (com.kh.tbrr.data.models.TraitData t : defTraits) {
            if (t != null) {
                traitMod -= t.getEvasionBonus();
            }
        }

        // 攻撃側のTraitによる命中ボーナス
        for (com.kh.tbrr.data.models.TraitData t : atkTraits) {
            if (t != null) {
                traitMod += t.getHitChanceBonus();
            }
        }

        int hitChance = base + statMod + condMod + traitMod;
        hitChance = Math.max(rules.getAccuracy().getMin(), Math.min(rules.getAccuracy().getMax(), hitChance));

        return new HitChanceDetails(hitChance, statMod, traitMod, condMod);
    }

    private HitResult checkHit(int attackerStat, int defenderStat, Integer overrideBaseChance, boolean targetDefending,
            java.util.List<BattleState.ActiveCombatCondition> atkConds,
            java.util.List<BattleState.ActiveCombatCondition> defConds,
            java.util.List<com.kh.tbrr.data.models.TraitData> atkTraits,
            java.util.List<com.kh.tbrr.data.models.TraitData> defTraits) {

        HitChanceDetails details = calculateHitChanceDetails(attackerStat, defenderStat, overrideBaseChance,
                targetDefending, atkConds, defConds, atkTraits, defTraits);
        int hitChance = details.finalChance;

        int roll = random.nextInt(100) + 1; // 1 〜 100

        // 96〜100 はファンブル（絶対ミス）
        if (roll >= 96) {
            return new HitResult(false, false);
        }
        // 1〜5 はクリティカル（絶対命中・BONUS同様のクリティカル倍率）
        if (roll <= 5) {
            return new HitResult(true, true);
        }

        return new HitResult(roll <= hitChance, false);
    }

    /**
     * ターン終了時の状態異常更新。DOTダメージおよびHP/SP再生を対象に適用してからターンを減算する。
     * 
     * @param conditions   更新対象の状態リスト
     * @param targetPlayer 対象のプレイヤー（nullなら敵対象）
     * @param targetEnemy  対象の敵（nullならプレイヤー対象）
     */
    private void updateConditionsForTarget(
            java.util.List<BattleState.ActiveCombatCondition> conditions,
            Player targetPlayer, EnemyData targetEnemy) {
        java.util.Iterator<BattleState.ActiveCombatCondition> it = conditions.iterator();
        boolean playerStatusChanged = false;
        while (it.hasNext()) {
            BattleState.ActiveCombatCondition c = it.next();
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());

            if (data != null && data.getModifiers() != null) {
                int effIntensity = getEffectiveIntensity(c, data);

                // --- DOTダメージ処理（継続ダメージでは睡眠 wakeOnDamage は解除しない） ---
                int defaultDmg = data.getModifiers().getDotDamage();
                int dotDmg = (defaultDmg > 0 && effIntensity > 0) ? effIntensity : defaultDmg;
                if (dotDmg > 0) {
                    if (targetPlayer != null) {
                        DamageResult dotResult = targetPlayer.applyBattleDamage(dotDmg, false);
                        String pName = targetPlayer.getName() != null ? targetPlayer.getName() : "プレイヤー";
                        String spMsg = "";
                        if (dotResult.actualSpDamage() > 0 && dotResult.actualHpDamage() > 0) {
                            spMsg = "（SP " + dotResult.actualSpDamage() + " 破壊 / HP " + dotResult.actualHpDamage()
                                    + "）";
                        } else if (dotResult.actualSpDamage() > 0 && dotResult.actualHpDamage() == 0) {
                            spMsg = "（SPで防護）";
                        }
                        ui.print("　→ ［" + data.getName() + "］" + pName + "に " + dotDmg + " のダメージ！" + spMsg);
                        playerStatusChanged = true;
                    } else if (targetEnemy != null) {
                        DamageResult dotResult = targetEnemy.applyBattleDamage(dotDmg, false);
                        String spMsg = "";
                        if (dotResult.actualSpDamage() > 0 && dotResult.actualHpDamage() > 0) {
                            spMsg = "（SP " + dotResult.actualSpDamage() + " 破壊 / HP " + dotResult.actualHpDamage()
                                    + "）";
                        } else if (dotResult.actualSpDamage() > 0 && dotResult.actualHpDamage() == 0) {
                            spMsg = "（SPで防護）";
                        }
                        ui.print("　→ ［" + data.getName() + "］" + targetEnemy.getName() + "に " + dotDmg + " のダメージ！"
                                + spMsg);
                    }
                }

                // --- HP再生処理（hpRegen > 0） ---
                int defaultHpRegen = data.getModifiers().getHpRegen();
                int hpRegen = (defaultHpRegen > 0 && effIntensity > 0) ? effIntensity : defaultHpRegen;
                if (hpRegen > 0) {
                    if (targetPlayer != null) {
                        targetPlayer.modifyHp(hpRegen);
                        String pName = targetPlayer.getName() != null ? targetPlayer.getName() : "プレイヤー";
                        ui.print("　→ ［" + data.getName() + "］" + pName + "のHPが " + hpRegen + " 回復した！");
                        playerStatusChanged = true;
                    } else if (targetEnemy != null) {
                        targetEnemy.setHp(Math.min(targetEnemy.getMaxHp(), targetEnemy.getHp() + hpRegen));
                        ui.print("　→ ［" + data.getName() + "］" + targetEnemy.getName() + "のHPが " + hpRegen
                                + " 回復した！");
                    }
                }

                // --- SP再生処理（spRegen > 0） ---
                int defaultSpRegen = data.getModifiers().getSpRegen();
                int spRegen = (defaultSpRegen > 0 && effIntensity > 0) ? effIntensity : defaultSpRegen;
                if (spRegen > 0) {
                    if (targetPlayer != null) {
                        targetPlayer.modifySp(spRegen);
                        String pName = targetPlayer.getName() != null ? targetPlayer.getName() : "プレイヤー";
                        ui.print("　→ ［" + data.getName() + "］" + pName + "のSPが " + spRegen + " 回復した！");
                        playerStatusChanged = true;
                    } else if (targetEnemy != null) {
                        targetEnemy.modifySp(spRegen);
                        ui.print("　→ ［" + data.getName() + "］" + targetEnemy.getName() + "のSPが " + spRegen
                                + " 回復した！");
                    }
                }
            }

            // --- ターン減算と効果切れ処理 ---
            if (c.getDuration() > 0) {
                c.decrementDuration();
                if (c.getDuration() == 0) {
                    it.remove(); // 効果切れ
                    if (data != null) {
                        ui.print("　→ ［" + data.getName() + "］の効果が切れた。");
                    }
                }
            }
        }
        if (playerStatusChanged && targetPlayer != null) {
            ui.printPlayerStatus(targetPlayer);
        }
    }

    /**
     * 状態インスタンスの実効強度を返す（intensity > 0 ならその値、0以下なら定義側の defaultIntensity）。
     */
    private int getEffectiveIntensity(BattleState.ActiveCombatCondition c, CombatConditionData data) {
        if (c != null && c.getIntensity() > 0) {
            return c.getIntensity();
        }
        return (data != null) ? data.getDefaultIntensity() : 0;
    }

    /**
     * アクティブな戦闘状態による基礎ステータス一時補正（実数値）を合算して返す。
     */
    private int calcConditionStatBonus(java.util.List<BattleState.ActiveCombatCondition> conditions, String statName) {
        if (conditions == null || statName == null || statName.isEmpty())
            return 0;
        String key = statName.toLowerCase();
        int bonus = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().getStatBonuses() != null) {
                Integer factor = data.getModifiers().getStatBonuses().get(key);
                if (factor != null && factor != 0) {
                    int effIntensity = getEffectiveIntensity(c, data);
                    bonus += factor * effIntensity;
                }
            }
        }
        return bonus;
    }

    private int calcConditionAccuracyBonus(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 0;
        int bonus = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry
                    .getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                double scale = data.getModifiers().getAccuracyIntensityScale();
                int effIntensity = getEffectiveIntensity(c, data);
                if (scale != 0.0 && effIntensity > 0) {
                    bonus += (int) (effIntensity * scale);
                } else {
                    bonus += data.getModifiers().getAccuracyBonus();
                }
            }
        }
        return bonus;
    }

    private int calcConditionAvoidanceBonus(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 0;
        int bonus = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry
                    .getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                double scale = data.getModifiers().getAvoidanceIntensityScale();
                int effIntensity = getEffectiveIntensity(c, data);
                if (scale != 0.0 && effIntensity > 0) {
                    bonus += (int) (effIntensity * scale);
                } else {
                    bonus += data.getModifiers().getAvoidanceBonus();
                }
            }
        }
        return bonus;
    }

    private double calcConditionDamageMultiplier(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 1.0;
        double mult = 1.0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry
                    .getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                if (data.getModifiers().isDamageDealtPercentUp()) {
                    int effIntensity = getEffectiveIntensity(c, data);
                    mult *= (1.0 + (effIntensity * 0.01));
                } else {
                    mult *= data.getModifiers().getDamageMultiplier();
                }
            }
        }
        return mult;
    }

    private int calcConditionDamageReduction(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 0;
        int reduction = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                reduction += data.getModifiers().getDamageReduction();
            }
        }
        return reduction;
    }

    private int calcConditionDamageTakenCutPercent(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 0;
        int cutPercent = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().getDamageTakenCutPercent() > 0) {
                int effIntensity = getEffectiveIntensity(c, data);
                cutPercent += (effIntensity > 0) ? effIntensity : data.getModifiers().getDamageTakenCutPercent();
            }
        }
        return Math.min(100, cutPercent);
    }

    private String getPreventActionConditionName(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return null;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().isPreventAction()) {
                return data.getName();
            }
        }
        return null;
    }

    private String getPreventMovementConditionName(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return null;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().isPreventMovement()) {
                return data.getName();
            }
        }
        return null;
    }

    private String getDisabledTagConditionName(
            java.util.List<BattleState.ActiveCombatCondition> conditions,
            java.util.List<String> abilityTags) {
        if (conditions == null || abilityTags == null || abilityTags.isEmpty())
            return null;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().getDisabledTags() != null) {
                java.util.List<String> disabled = data.getModifiers().getDisabledTags();
                if (abilityTags.stream().anyMatch(disabled::contains)) {
                    return data.getName();
                }
            }
        }
        return null;
    }

    /**
     * 直接攻撃で実ダメージ（HPまたはSPダメージが1以上）が発生した際、wakeOnDamage == true な状態を解除する。
     */
    private void checkAndWakeOnDamage(
            java.util.List<BattleState.ActiveCombatCondition> conditions,
            String targetName,
            DamageResult dmgResult) {
        if (conditions == null || dmgResult == null)
            return;
        if (dmgResult.actualHpDamage() <= 0 && dmgResult.actualSpDamage() <= 0)
            return;

        java.util.Iterator<BattleState.ActiveCombatCondition> it = conditions.iterator();
        while (it.hasNext()) {
            BattleState.ActiveCombatCondition c = it.next();
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null && data.getModifiers().isWakeOnDamage()) {
                it.remove();
                ui.print("　→ " + targetName + "は攻撃の衝撃で［" + data.getName() + "］から目を覚ました！");
            }
        }
    }

    private static class HitResult {
        public final boolean isHit;
        public final boolean isCritical;

        public HitResult(boolean isHit, boolean isCritical) {
            this.isHit = isHit;
            this.isCritical = isCritical;
        }
    }

    /**
     * 耐性判定の結果を保持する内部クラス。
     * finalDamage: 補正後のダメージ値
     * isAbsorb: 吸収が発動した場合true（呼び出し元でSP増加処理を行う）
     * isImmune: 無効が発動した場合true（呼び出し元で追加効果付与をスキップする）
     * modifierName: 適用された耐性名（なければnull）
     */
    private static class DamageModifierResult {
        public final int finalDamage;
        public final boolean isAbsorb;
        public final boolean isImmune;
        public final String modifierName;

        public DamageModifierResult(int finalDamage, boolean isAbsorb, boolean isImmune, String modifierName) {
            this.finalDamage = finalDamage;
            this.isAbsorb = isAbsorb;
            this.isImmune = isImmune;
            this.modifierName = modifierName;
        }
    }

    /**
     * 攻撃タグと防御側のDAMAGE_MODIFIER型Traitを照らし合わせ、 ダメージ補正結果を返す。
     *
     * 優先順位: ABSORB > IMMUNE > RESIST > WEAKNESS（最上位の1つのみ適用）
     *
     * @param defenderTraits 防御側のアクティブなTrait一覧
     * @param attackTags     攻撃側のタグ一覧
     * @param damage         耐性判定前のダメージ値
     * @return 補正後のダメージ結果
     */
    private DamageModifierResult resolveAttackDamageModifier(
            java.util.List<TraitData> defenderTraits,
            java.util.List<String> attackTags,
            int damage) {

        if (defenderTraits == null || attackTags == null || attackTags.isEmpty()) {
            return new DamageModifierResult(damage, false, false, null);
        }

        // ヒットした耐性効果の最高優先度を追跡する
        // 優先度: ABSORB=4, IMMUNE=3, RESIST=2, WEAKNESS=1
        int bestPriority = 0;
        String bestEffect = null;
        String bestTraitName = null;

        for (TraitData trait : defenderTraits) {
            if (trait == null || !"DAMAGE_MODIFIER".equals(trait.getType()))
                continue;
            if (trait.getDamageModifierEffect() == null)
                continue;
            if (trait.getTargetTags() == null || trait.getTargetTags().isEmpty())
                continue;

            // 攻撃タグとtargetTagsのOR判定
            boolean matched = attackTags.stream().anyMatch(tag -> trait.getTargetTags().contains(tag));
            if (!matched)
                continue;

            int priority = switch (trait.getDamageModifierEffect()) {
                case "ABSORB" -> 4;
                case "IMMUNE" -> 3;
                case "RESIST" -> 2;
                case "WEAKNESS" -> 1;
                default -> 0;
            };

            if (priority > bestPriority) {
                bestPriority = priority;
                bestEffect = trait.getDamageModifierEffect();
                bestTraitName = trait.getName();
            }
        }

        if (bestEffect == null) {
            // 該当する耐性なし
            return new DamageModifierResult(damage, false, false, null);
        }

        return switch (bestEffect) {
            case "ABSORB" -> new DamageModifierResult(damage, true, false, bestTraitName);
            case "IMMUNE" -> new DamageModifierResult(0, false, true, bestTraitName);
            case "RESIST" -> new DamageModifierResult((int) (damage * 0.5), false, false, bestTraitName);
            case "WEAKNESS" -> new DamageModifierResult((int) (damage * 2.0), false, false, bestTraitName);
            default -> new DamageModifierResult(damage, false, false, null);
        };
    }

    /**
     * プレイヤー側の攻撃ダメージを敵に適用する共通パイプライン。
     * 固定軽減 → 防御半減 → 割合カット → 耐性Trait（DAMAGE_MODIFIER） → SP/HP適用（またはSP吸収回復） → メイン＆サブウィンドウログ出力 → 被弾覚醒
     * を一元管理する。
     * 
     * @return SP/HPへの実ダメージ結果（DamageResult）。吸収・無効時は null。
     */
    private DamageResult applyAttackDamageToEnemy(
            EnemyData enemy,
            int preMitigationDamage,
            java.util.List<String> attackTags,
            boolean isCritical,
            double critMult,
            String hitPrefix,
            String diceDetailMsg) {

        // 2. 敵の固定ダメージ軽減（金属系の敵本体 + 敵Trait + 敵Condition）
        int enemyDmgReduction = enemy.getDamageReduction();
        for (com.kh.tbrr.data.models.TraitData t : getActiveEnemyTraits()) {
            if (t != null) {
                enemyDmgReduction += t.getDamageReduction();
            }
        }
        enemyDmgReduction += calcConditionDamageReduction(state.getEnemyConditions());
        int reducedDamage = preMitigationDamage;
        if (enemyDmgReduction > 0) {
            reducedDamage = Math.max(0, reducedDamage - enemyDmgReduction);
        }

        // 3. 防御半減
        if (state.isEnemyDefending()) {
            reducedDamage /= 2;
        }

        // 4. 割合カット（鉄壁等の damageTakenCutPercent）
        int cutPercent = calcConditionDamageTakenCutPercent(state.getEnemyConditions());
        if (cutPercent > 0) {
            reducedDamage = (int) (reducedDamage * (1.0 - Math.min(100, cutPercent) * 0.01));
        }

        // 5. 耐性判定（DAMAGE_MODIFIER型Trait）
        DamageModifierResult modResult = resolveAttackDamageModifier(
                getActiveEnemyTraits(), attackTags, reducedDamage);

        String lead = isCritical ? "　→ クリティカル！ " : "　→ ";
        String reductionMsg = enemyDmgReduction > 0 ? "（" + enemyDmgReduction + " 軽減）" : "";
        String detailPart = (diceDetailMsg != null && !diceDetailMsg.isEmpty()) ? " " + diceDetailMsg : "";

        if (modResult.isAbsorb) {
            // 吸収：HPダメージなし、SPを増加
            int newSp = Math.min(9999, enemy.getCurrentSp() + modResult.finalDamage);
            enemy.setCurrentSp(newSp);
            ui.print("　→ " + enemy.getName() + "は攻撃を吸収した！（SP " + modResult.finalDamage + " 回復）" + reductionMsg
                    + detailPart);
            if (ui instanceof JavaFXUI) {
                ((JavaFXUI) ui).appendBattleLog(enemy.getName() + "の攻撃吸収！SP回復"
                        + (isCritical ? "［クリティカル］" : ""));
            }
            return null;
        } else {
            // 6. 通常ダメージ処理（SP→HPの順）
            boolean isPenetrating = false;
            DamageResult dmgResult = enemy.applyBattleDamage(modResult.finalDamage, isPenetrating);
            int hpDamage = dmgResult.actualHpDamage();
            int spAbsorbed = dmgResult.actualSpDamage();

            String modifierMsg = modResult.modifierName != null ? "（" + modResult.modifierName + "）" : "";
            String spMsg = "";
            if (spAbsorbed > 0 && hpDamage > 0) {
                spMsg = "（SP " + spAbsorbed + " 破壊 / HP " + hpDamage + "）";
            } else if (spAbsorbed > 0 && hpDamage == 0) {
                spMsg = "（SPで防護）";
            }
            ui.print(lead + enemy.getName() + "に " + modResult.finalDamage + " のダメージ！"
                    + modifierMsg + spMsg + reductionMsg + detailPart);

            // サブウィンドウのログに要約を追記
            if (ui instanceof JavaFXUI) {
                String logSummary = enemy.getName() + "に " + modResult.finalDamage + " ダメージ"
                        + (isCritical ? "［クリティカル］" : "")
                        + (modResult.modifierName != null ? "［" + modResult.modifierName + "］" : "")
                        + (spAbsorbed > 0 ? "（SP " + spAbsorbed + " 破壊 / HP " + hpDamage + "）" : "");
                ((JavaFXUI) ui).appendBattleLog(logSummary);
            }

            // 実ダメージ発生時の睡眠等解除（その攻撃自身の追加効果付与より前）
            checkAndWakeOnDamage(state.getEnemyConditions(), enemy.getName(), dmgResult);

            return modResult.isImmune ? null : dmgResult;
        }
    }

    /**
     * 攻撃命中時に武器側の CombatCondition 付与（applyCombatConditions）を発動するかを判定する。
     * <p>
     * 発動範囲（通常攻撃のみ・オフハンド除外など）を後から調整しやすいよう、本メソッドに判定を集約する。
     * </p>
     */
    private boolean shouldApplyWeaponConditions(AbilityData ability, Item weapon, boolean isOffHand) {
        if (weapon == null || weapon.getApplyCombatConditions() == null || weapon.getApplyCombatConditions().isEmpty()) {
            return false;
        }
        if (isOffHand) {
            return true; // オフハンド追撃（将来無効にする場合はここを false に変更）
        }
        // 主攻撃・機会攻撃：武器継承アビリティで発動（将来通常攻撃のみにする場合は "basic_attack".equals(ability.getId()) へ変更）
        return ability != null && Boolean.TRUE.equals(ability.getInheritWeapon());
    }

    /**
     * プレイヤー側の攻撃（アビリティおよび使用武器）によるCombatCondition付与。
     * 実処理は共通メソッド {@link #applyCombatConditions} に委譲する（SP防壁判定もそちらで行う）。
     */
    private void applyAbilityConditionsToEnemy(
            EnemyData enemy, AbilityData ability, DamageResult dmgResult, Item weapon, boolean isOffHand) {
        if (dmgResult == null) {
            return;
        }
        if (ability != null && ability.getApplyCombatConditions() != null) {
            applyCombatConditions(
                    state.getEnemyConditions(),
                    enemy.getName(),
                    ability.getApplyCombatConditions(),
                    dmgResult,
                    enemy.getCurrentSp());
        }
        if (shouldApplyWeaponConditions(ability, weapon, isOffHand)) {
            applyCombatConditions(
                    state.getEnemyConditions(),
                    enemy.getName(),
                    weapon.getApplyCombatConditions(),
                    dmgResult,
                    enemy.getCurrentSp());
        }
    }

    /**
     * 攻撃命中時のCombatCondition付与を判定・適用する共通メソッド（プレイヤー→敵／敵→プレイヤー共通）。
     * <ul>
     * <li>吸収または無効（dmgResult == null）の場合は付与しない。</li>
     * <li>ダメージ0（デバフ専用技や固定軽減による0ダメージ）でも付与判定を行う。</li>
     * <li>SP防壁：ダメージをSPで受け止め切った一撃、またはダメージ0で対象に現在SPが1以上残っている場合は、
     * spBlockable な状態異常（ハードCC）は付与されない。ただし付与設定の ignoreSpBlock が true なら貫通する。</li>
     * <li>各付与エントリは完全に独立して判定し、防がれても break せず continue で次の付与へ進む。</li>
     * </ul>
     * ※AP不足の自爆転倒や self 系アビリティの自己付与は別経路のため、本メソッドの対象外。
     */
    private void applyCombatConditions(
            java.util.List<BattleState.ActiveCombatCondition> targetConditions,
            String targetName,
            java.util.List<ConditionApplication> applications,
            DamageResult dmgResult,
            int targetCurrentSp) {
        if (applications == null || applications.isEmpty() || dmgResult == null) {
            return;
        }

        // SP防壁判定：HPダメージが0 かつ（SPでダメージを受け止めた または ダメージ0だが現在SPが1以上残っている）
        boolean spBlocked = (dmgResult.actualHpDamage() == 0)
                && (dmgResult.actualSpDamage() > 0 || targetCurrentSp > 0);

        for (ConditionApplication app : applications) {
            int r = random.nextInt(100) + 1; // 1-100
            if (r > app.getChance()) {
                continue;
            }

            CombatConditionData cData = CombatConditionRegistry.getConditionById(app.getConditionId());

            // SP防壁判定（確率判定に成功した後で行う）
            if (cData != null && cData.isSpBlockable() && !app.isIgnoreSpBlock() && spBlocked) {
                ui.print("　→ " + targetName + "は［" + cData.getName() + "］から即座に立ち直った！");
                if (ui instanceof JavaFXUI) {
                    ((JavaFXUI) ui).appendBattleLog(targetName + "は［" + cData.getName() + "］を防いだ（SP残存）");
                }
                continue;
            }

            applyCondition(targetConditions, app.getConditionId(),
                    app.getIntensity(), app.getDuration());
            if (cData != null) {
                ui.print("　→ " + targetName + "は［" + cData.getName() + "］状態になった！");
            }
        }
    }

    /**
     * 戦闘状態を対象リストに付与する共通メソッド。
     * intensity <= 0 の場合は定義側の defaultIntensity で補完し、
     * CombatConditionData の stackRule に従って重複時の挙動を分岐する。
     *
     * <ul>
     * <li>ACCUMULATE : 実効強度を合算し、ターンは新しい値で上書きする（dot・再生向け）</li>
     * <li>MAX_ONLY : 複数インスタンスをそのまま保持する（判定時に最大強度を参照）</li>
     * <li>EXTEND : ターンを加算して延長し、強度は大きい方を採用する</li>
     * <li>REFRESH : 残りターンと実効強度のそれぞれ大きい方を採用する（デフォルト）</li>
     * </ul>
     */
    private void applyCondition(
            java.util.List<BattleState.ActiveCombatCondition> conditions,
            String conditionId, int intensity, int duration) {

        CombatConditionData def = CombatConditionRegistry.getConditionById(conditionId);
        if (intensity <= 0 && def != null) {
            intensity = def.getDefaultIntensity();
        }
        String rule = (def != null && def.getStackRule() != null) ? def.getStackRule() : "REFRESH";

        switch (rule) {
            case "ACCUMULATE": {
                // 既存のインスタンスを探して実効強度を合算、ターンは新しい値で上書き
                java.util.Optional<BattleState.ActiveCombatCondition> existing = conditions.stream()
                        .filter(c -> c.getConditionId().equals(conditionId)).findFirst();
                if (existing.isPresent()) {
                    int currentEff = getEffectiveIntensity(existing.get(), def);
                    existing.get().setIntensity(currentEff + intensity);
                    existing.get().setDuration(duration);
                } else {
                    conditions.add(new BattleState.ActiveCombatCondition(conditionId, duration, intensity));
                }
                break;
            }
            case "MAX_ONLY": {
                // 複数インスタンスをそのまま保持（判定側で最大強度を使う）
                conditions.add(new BattleState.ActiveCombatCondition(conditionId, duration, intensity));
                break;
            }
            case "EXTEND": {
                // ターンを加算して延長、強度は大きい方を採用
                java.util.Optional<BattleState.ActiveCombatCondition> existing = conditions.stream()
                        .filter(c -> c.getConditionId().equals(conditionId)).findFirst();
                if (existing.isPresent()) {
                    if (existing.get().getDuration() == -1 || duration == -1) {
                        existing.get().setDuration(-1);
                    } else {
                        existing.get().setDuration(existing.get().getDuration() + duration);
                    }
                    int currentEff = getEffectiveIntensity(existing.get(), def);
                    existing.get().setIntensity(Math.max(currentEff, intensity));
                } else {
                    conditions.add(new BattleState.ActiveCombatCondition(conditionId, duration, intensity));
                }
                break;
            }
            default: { // "REFRESH": 残りターンと実効強度のそれぞれ大きい方を採用
                java.util.Optional<BattleState.ActiveCombatCondition> existing = conditions.stream()
                        .filter(c -> c.getConditionId().equals(conditionId)).findFirst();
                if (existing.isPresent()) {
                    if (existing.get().getDuration() == -1 || duration == -1) {
                        existing.get().setDuration(-1);
                    } else {
                        existing.get().setDuration(Math.max(existing.get().getDuration(), duration));
                    }
                    int currentEff = getEffectiveIntensity(existing.get(), def);
                    existing.get().setIntensity(Math.max(currentEff, intensity));
                } else {
                    conditions.add(new BattleState.ActiveCombatCondition(conditionId, duration, intensity));
                }
                break;
            }
        }

        // 行動不可（preventAction）の状態が付与された時点で防御状態を解除（プレイヤーはスタンスも「なし」にリセット）
        if (state != null && def != null && def.getModifiers() != null && def.getModifiers().isPreventAction()) {
            if (conditions == state.getPlayerConditions()) {
                state.setCurrentPlayerStance("なし");
                state.setPlayerDefending(false);
            } else if (conditions == state.getEnemyConditions()) {
                state.setEnemyDefending(false);
            }
        }
    }

    /**
     * MAX_ONLY 方式の状態について、対象リストの中から指定IDの最大 intensity を返す。
     * 該当する状態がなければ 0 を返す。
     */
    private int getMaxConditionIntensity(
            java.util.List<BattleState.ActiveCombatCondition> conditions, String conditionId) {
        return conditions.stream()
                .filter(c -> c.getConditionId().equals(conditionId))
                .mapToInt(BattleState.ActiveCombatCondition::getIntensity)
                .max()
                .orElse(0);
    }

    /**
     * ScalingData に基づいてプレイヤーのSP増加量を計算する。
     * BattleManager の getCombatStat() を通じてステータスを解決する。
     *
     * @param scalingData SP計算式の定義
     * @return 計算されたSP増加量（最小値0）
     */
    private int calculateSpGainForPlayer(ScalingData scalingData) {
        return calculateScalingForPlayer(scalingData);
    }

    /**
     * ScalingData に基づいてプレイヤーのステータススケーリング値を計算する。
     */
    private int calculateScalingForPlayer(ScalingData scalingData) {
        if (scalingData == null)
            return 0;
        int total = scalingData.getBase();
        if (scalingData.getScalings() != null) {
            for (java.util.Map.Entry<String, Double> entry : scalingData.getScalings().entrySet()) {
                total += (int) (getCombatStat(player, entry.getKey()) * entry.getValue());
            }
        }
        return Math.max(0, total);
    }

    /**
     * ScalingData に基づいて敵のステータススケーリング値を計算する（一時ステータス補正込み）。
     */
    private int calculateScalingForEnemy(ScalingData scalingData, EnemyData enemy) {
        if (scalingData == null || enemy == null)
            return 0;
        int total = scalingData.getBase();
        if (scalingData.getScalings() != null) {
            for (java.util.Map.Entry<String, Double> entry : scalingData.getScalings().entrySet()) {
                total += (int) (getEnemyCombatStat(enemy, entry.getKey()) * entry.getValue());
            }
        }
        return Math.max(0, total);
    }

    /**
     * プレイヤーの付与されている CombatCondition からイニシアチブボーナスを合算する。
     */
    private int calcConditionInitiativeBonusForPlayer(java.util.List<BattleState.ActiveCombatCondition> conditions) {
        if (conditions == null)
            return 0;
        int bonus = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                ScalingData scaling = data.getModifiers().getInitiativeScaling();
                if (scaling != null) {
                    bonus += calculateScalingForPlayer(scaling);
                }
            }
        }
        return bonus;
    }

    /**
     * 敵の付与されている CombatCondition からイニシアチブボーナスを合算する。
     */
    private int calcConditionInitiativeBonusForEnemy(java.util.List<BattleState.ActiveCombatCondition> conditions, EnemyData enemy) {
        if (conditions == null || enemy == null)
            return 0;
        int bonus = 0;
        for (BattleState.ActiveCombatCondition c : conditions) {
            CombatConditionData data = CombatConditionRegistry.getConditionById(c.getConditionId());
            if (data != null && data.getModifiers() != null) {
                ScalingData scaling = data.getModifiers().getInitiativeScaling();
                if (scaling != null) {
                    bonus += calculateScalingForEnemy(scaling, enemy);
                }
            }
        }
        return bonus;
    }
}
