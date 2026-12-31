// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 질문 임베딩을 붙잡아 두는 시험용 대체: 모델을 기다리는 동안 DB 연결·잠금을 쥐는지 잰다
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.ekl.core.ai.RetrievalModelPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The question embedding, held on request: while a test has {@link #hold} set, every question waits inside the
 * embedding call until the test releases it, as if the GPU server were slow. Index jobs ({@code documents}) are
 * unchanged.
 */
public class HeldQueryEmbedding implements TextEmbedding {
    private static volatile Hold hold;
    private final TextEmbedding model;

    public HeldQueryEmbedding(ObjectProvider<RetrievalModelPort> models) {
        this.model = new ModelTextEmbedding(models);
    }

    /** Holds the next {@code questions} embeddings until {@link Hold#release()}. */
    public static Hold hold(int questions) {
        var next = new Hold(questions);
        hold = next;
        return next;
    }

    @Override
    public String query(EmbeddingModel model, String question) {
        var current = hold;
        if (current != null) current.waitHere();
        return this.model.query(model, question);
    }

    @Override
    public List<String> documents(EmbeddingModel model, List<String> texts) {
        return this.model.documents(model, texts);
    }

    public static final class Hold {
        private final CountDownLatch arrived;
        private final CountDownLatch released = new CountDownLatch(1);
        /** Whether a transaction was open in each held call. */
        public final List<Boolean> inTransaction = new CopyOnWriteArrayList<>();

        private Hold(int questions) {
            arrived = new CountDownLatch(questions);
        }

        private void waitHere() {
            inTransaction.add(TransactionSynchronizationManager.isActualTransactionActive());
            arrived.countDown();
            try {
                released.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        public boolean allArrived(long seconds) throws InterruptedException {
            return arrived.await(seconds, TimeUnit.SECONDS);
        }

        public void release() {
            hold = null;
            released.countDown();
        }
    }
}
