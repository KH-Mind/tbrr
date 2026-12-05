package com.kh.tbrr.data.models;

import java.util.ArrayList;
import java.util.List;

/**
 * 戦闘中のプレイヤーのムーブ（移動）選択肢を一元管理するenum。
 * UIコンボボックスの選択肢生成と、BattleManagerでの移動先計算の両方から参照される。
 */
public enum BattleMove {
    FORWARD("前進", null),
    STOP("停止", null),
    BACKWARD("後退", null),
    TARGET_0("0:至近へ", 0),
    TARGET_1("1:近へ", 1),
    TARGET_2("2:中へ", 2),
    TARGET_3("3:遠へ", 3),
    TARGET_4("4:超遠へ", 4);

    public static final int MIN_DISTANCE = 0;
    public static final int MAX_DISTANCE = 4;

    private final String label;
    private final Integer targetDistance;

    BattleMove(String label, Integer targetDistance) {
        this.label = label;
        this.targetDistance = targetDistance;
    }

    public String getLabel() {
        return label;
    }

    public Integer getTargetDistance() {
        return targetDistance;
    }

    /**
     * UIコンボボックスに表示するラベル一覧を定義順で返す。
     */
    public static List<String> labels() {
        List<String> result = new ArrayList<>(values().length);
        for (BattleMove move : values()) {
            result.add(move.label);
        }
        return result;
    }

    /**
     * UI表示ラベルからBattleMoveを逆引きする。未一致・null時はSTOPを返す。
     */
    public static BattleMove fromLabel(String label) {
        if (label == null) {
            return STOP;
        }
        for (BattleMove move : values()) {
            if (move.label.equals(label)) {
                return move;
            }
        }
        return STOP;
    }

    /**
     * 現在距離と移動幅から、0〜4にクランプした移動後の距離を算出する。
     * 目標距離指定の場合は目標距離を通り過ぎないように制限する。
     */
    public int calculateNewDistance(int currentDistance, int moveAmount) {
        int clampedCurrent = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, currentDistance));
        int step = Math.max(0, moveAmount);

        if (targetDistance != null) {
            int target = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, targetDistance));
            if (clampedCurrent == target) {
                return clampedCurrent;
            }
            if (clampedCurrent > target) {
                return Math.max(target, clampedCurrent - step);
            }
            return Math.min(target, clampedCurrent + step);
        }

        switch (this) {
            case FORWARD:
                return Math.max(MIN_DISTANCE, clampedCurrent - step);
            case BACKWARD:
                return Math.min(MAX_DISTANCE, clampedCurrent + step);
            case STOP:
            default:
                return clampedCurrent;
        }
    }

    /**
     * 実移動量（delta）に応じた行動宣言ログ用の実移動方向ラベル（前進 / 後退 / 停止）を返す。
     */
    public String resolveDirectionLabel(int currentDistance, int moveAmount) {
        int newDistance = calculateNewDistance(currentDistance, moveAmount);
        int delta = newDistance - currentDistance;
        if (delta < 0) {
            return FORWARD.label;
        }
        if (delta > 0) {
            return BACKWARD.label;
        }
        return STOP.label;
    }
}
