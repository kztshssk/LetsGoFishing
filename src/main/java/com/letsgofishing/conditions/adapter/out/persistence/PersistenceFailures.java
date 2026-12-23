package com.letsgofishing.conditions.adapter.out.persistence;

/** 永続化アダプタの DB の失敗のログに使う補助。 */
final class PersistenceFailures {

    private PersistenceFailures() {}

    /** 例外の型の名前だけを返す（SQL の例外のメッセージには値が入りうるため、本文は出さない）。 */
    // 原因の連鎖が自分を指すかは同一性で判定する（Throwable は equals を同一性のまま使う）
    @SuppressWarnings("ReferenceEquality")
    static String detail(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root == e
                ? e.getClass().getSimpleName()
                : e.getClass().getSimpleName() + " caused by " + root.getClass().getSimpleName();
    }
}
