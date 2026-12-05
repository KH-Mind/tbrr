package com.kh.tbrr.data.models;

public class BattleCommand {
    private String move;
    private String action;
    private String stance;
    private String special;

    public BattleCommand(String move, String action, String stance, String special) {
        this.move = move;
        this.action = action;
        this.stance = stance;
        this.special = special;
    }

    public String getMove() { return move; }
    public String getAction() { return action; }
    public String getStance() { return stance; }
    public String getSpecial() { return special; }

    /**
     * 解決済みの実移動方向ラベルを用いて行動宣言ログ用の文字列を生成する。
     */
    public String formatWithResolvedMove(String resolvedMove) {
        String moveLabel = (resolvedMove != null) ? resolvedMove : BattleMove.STOP.getLabel();
        String spStr = (special != null && !special.equals("なし")) ? "［" + special + "］" : "なし";
        return String.format("［ムーブ: %s | アクション: %s | スタンス: %s | 特殊: %s］", moveLabel, action, stance, spStr);
    }

    @Override
    public String toString() {
        return formatWithResolvedMove(move);
    }
}
