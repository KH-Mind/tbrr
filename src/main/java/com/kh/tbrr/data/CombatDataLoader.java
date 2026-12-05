package com.kh.tbrr.data;

import com.kh.tbrr.data.models.*;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.Gson;

public class CombatDataLoader {
    private static final Gson GSON = new Gson();
    private static CombatBaseRules baseRules;
    private static Map<String, AbilityData> abilities = new HashMap<>();
    private static Map<String, StanceData> stances = new HashMap<>();
    private static boolean traitsLoaded = false;

    public static CombatBaseRules getBaseRules() {
        if (baseRules == null) {
            baseRules = loadJson("/data/battle/combat_base_rules.json", CombatBaseRules.class);
        }
        return baseRules;
    }

    // アビリティデータのサブフォルダ（探索順）
    private static final String[] ABILITY_FOLDERS = {
            "common_abilities", // 通常・汎用アビリティ
            "common_magic", // 通常・汎用アビリティ
            "upgradable_magic", // アップグレード対応魔法
            "test_abilities" // テスト用アビリティ
    };

    public static AbilityData getAbility(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        if (!abilities.containsKey(id)) {
            AbilityData data = null;
            if (id.contains("/")) {
                // "enemies/light_attack" のようにパス付きIDの場合は直指定で読み込む
                data = loadJson("/data/battle/abilities/" + id + ".json", AbilityData.class);
            } else {
                // 1. サブフォルダ配列（ABILITY_FOLDERS）を順に探索
                for (String folder : ABILITY_FOLDERS) {
                    data = loadJson("/data/battle/abilities/" + folder + "/" + id + ".json", AbilityData.class);
                    if (data != null) {
                        break;
                    }
                }
                // 2. 見つからなければ後方互換として直下を確認
                if (data == null) {
                    data = loadJson("/data/battle/abilities/" + id + ".json", AbilityData.class);
                }
            }
            if (data != null) {
                abilities.put(id, data);
            }
        }
        return abilities.get(id);
    }

    public static StanceData getStance(String id) {
        if (!stances.containsKey(id)) {
            StanceData data = loadJson("/data/battle/stances/" + id + ".json", StanceData.class);
            if (data != null) {
                stances.put(id, data);
            }
        }
        return stances.get(id);
    }

    private static boolean stancesLoaded = false;

    /**
     * 現在存在するスタンスを初期ロードする。
     * UIの名前からの逆引き用。
     */
    public static void loadAllStances() {
        if (stancesLoaded)
            return;
        try {
            java.io.InputStream is = CombatDataLoader.class.getResourceAsStream("/data/battle/stances/stance_list.txt");
            if (is != null) {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String id = line.replace(".json", "").trim();
                        if (!id.isEmpty()) {
                            getStance(id);
                        }
                    }
                }
            } else {
                System.err.println("stance_list.txt not found!");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        stancesLoaded = true;
    }

    /**
     * 表示名からロード済みのスタンスデータを検索して返す。
     */
    public static StanceData getStanceByName(String name) {
        if (name == null || name.isEmpty() || "なし".equals(name))
            return null;
        for (StanceData data : stances.values()) {
            if (name.equals(data.getName())) {
                return data;
            }
        }
        return null;
    }

    /**
     * ロード済みの全スタンスデータを返す。
     */
    public static java.util.Collection<StanceData> getAllStances() {
        return stances.values();
    }

    /**
     * 全TraitJSONを読み込んでTraitRegistryへ登録する。
     * battle開始時に1度だけ呼ばれる想定（二重読み込み防止済み）。
     */
    public static void loadAllTraits() {
        if (traitsLoaded)
            return;
        loadTraitsFromFile("/data/battle/traits/basic_traits.json");
        loadTraitsFromFile("/data/battle/traits/class_traits.json");
        loadTraitsFromFile("/data/battle/traits/systemic_traits.json");
        loadTraitsFromFile("/data/battle/traits/initiative_traits.json");
        loadTraitsFromFile("/data/battle/traits/armor_traits.json");
        loadTraitsFromFile("/data/battle/traits/accessory_traits.json");
        loadTraitsFromFile("/data/battle/traits/granted_ability_traits.json");
        loadTraitsFromFile("/data/battle/traits/damage_modifier_traits.json");
        traitsLoaded = true;
    }

    private static void loadTraitsFromFile(String path) {
        try (InputStream is = CombatDataLoader.class.getResourceAsStream(path)) {
            if (is == null) {
                System.out.println("[CombatDataLoader] Trait file not found (skipped): " + path);
                return;
            }
            TraitData[] traits = GSON.fromJson(
                    new InputStreamReader(is, StandardCharsets.UTF_8), TraitData[].class);
            if (traits != null) {
                for (TraitData t : traits) {
                    TraitRegistry.register(t);
                }
                System.out.println("[CombatDataLoader] Loaded " + traits.length + " traits from: " + path);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static <T> T loadJson(String path, Class<T> clazz) {
        try (InputStream is = CombatDataLoader.class.getResourceAsStream(path)) {
            if (is != null) {
                return GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), clazz);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
}
