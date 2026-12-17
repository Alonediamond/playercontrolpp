package com.alonediamond.playercontrolpp.interaction;

/** 只标记客户端自动取产物的同步调用，离开点击栈立即恢复玩家手动合成。 */
public final class WorkstationClick {
    private static Thread owner;

    private WorkstationClick() {}

    public static boolean isAutomated() {
        return Thread.currentThread() == owner;
    }

    public static void takeResult(Runnable click) {
        Thread previous = owner;
        owner = Thread.currentThread();
        try {
            click.run();
        } finally {
            owner = previous;
        }
    }
}
