package appeng.client.gui.implementations;

import appeng.util.partitionlist.OreFilterPartitionList;

enum OreFilterOperator {

    OR("|"),
    AND("&"),
    EXCLUDE("&!");

    final String symbol;

    OreFilterOperator(String symbol) {
        this.symbol = symbol;
    }

    OreFilterOperator next() {
        return switch (this) {
            case OR -> AND;
            case AND -> EXCLUDE;
            case EXCLUDE -> OR;
        };
    }

    String apply(String current, String name, boolean rightClick, boolean shift) {
        if (rightClick && !shift) return name;
        if (OreFilterPartitionList.isRegex(current)) return current;
        OreFilterOperator op = shift ? (rightClick ? EXCLUDE : AND) : this;
        String operand = op == EXCLUDE ? "!" + name : name;
        if (current.trim().isEmpty()) return operand;
        return current + (op == OR ? " | " : " & ") + operand;
    }
}
