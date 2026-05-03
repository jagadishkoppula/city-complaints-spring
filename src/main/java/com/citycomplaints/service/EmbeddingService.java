package com.citycomplaints.service;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.citycomplaints.config.AppConfigProperties;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import java.util.Map;

/**
 * Sentence embedding service using ONNX Runtime — mirrors Python's services/embedding.py.
 *
 * Uses all-MiniLM-L6-v2 (384-dim output). The ONNX model and vocab.txt must be
 * downloaded separately and placed at the paths configured in application.yml:
 *
 *   app.embedding.model-path   (default: models/all-MiniLM-L6-v2.onnx)
 *   app.embedding.vocab-path   (default: models/vocab.txt)
 *
 * Download commands:
 *   mkdir -p models
 *   curl -L https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/main/onnx/model.onnx \
 *        -o models/all-MiniLM-L6-v2.onnx
 *   curl -L https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/main/vocab.txt \
 *        -o models/vocab.txt
 *
 * If the model is not present, encodeText() returns a zero vector and logs a warning.
 * The service degrades gracefully so the API still starts without the model.
 *
 * Threading: ONNX inference is CPU-bound (~15 ms). We run it on a dedicated
 * virtual-thread executor so the servlet thread is never blocked during inference.
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private static final int EMBEDDING_DIM = 384;

    private final AppConfigProperties config;
    private final BertTokenizer tokenizer = new BertTokenizer();

    private OrtEnvironment ortEnv;
    private OrtSession ortSession;
    private boolean modelLoaded = false;

    // Dedicated executor for CPU-bound ONNX inference — mirrors Python's run_in_executor
    private final Executor inferenceExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public EmbeddingService(AppConfigProperties config) {
        this.config = config;
    }

    @PostConstruct
    public void loadModel() {
        String modelPath = config.getEmbedding().getModelPath();
        String vocabPath = config.getEmbedding().getVocabPath();

        if (!new File(modelPath).exists()) {
            log.warn("embedding_model_not_found path={} — encodeText() will return zero vectors. " +
                     "Download the model to enable real embeddings.", modelPath);
            return;
        }

        try {
            tokenizer.loadVocab(vocabPath);
            ortEnv = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(1);
            ortSession = ortEnv.createSession(modelPath, opts);
            modelLoaded = true;
            log.info("embedding_model_ready model={} dim={}", config.getEmbedding().getModel(), EMBEDDING_DIM);
        } catch (Exception e) {
            log.error("embedding_model_load_failed error={} — degrading to zero vectors", e.getMessage());
        }
    }

    @PreDestroy
    public void close() {
        try {
            if (ortSession != null) ortSession.close();
            if (ortEnv != null) ortEnv.close();
        } catch (Exception e) {
            log.warn("embedding_cleanup_error error={}", e.getMessage());
        }
    }

    /**
     * Encode text to a 384-dim embedding vector, running ONNX inference on a
     * virtual thread so the caller's thread is not blocked during CPU inference.
     */
    public CompletableFuture<float[]> encodeTextAsync(String text) {
        return CompletableFuture.supplyAsync(() -> encodeText(text), inferenceExecutor);
    }

    /**
     * Blocking encode — safe to call from virtual threads (no carrier thread blocking).
     */
    public float[] encodeText(String text) {
        if (!modelLoaded) {
            log.warn("embedding_model_not_loaded text_chars={}", text.length());
            return new float[EMBEDDING_DIM];
        }

        long t0 = System.currentTimeMillis();
        try {
            BertTokenizer.TokenizerOutput tokens = tokenizer.tokenize(text);
            float[] embedding = runInference(tokens);
            log.debug("embedding_encoded text_chars={} encode_ms={} dims={}",
                text.length(), System.currentTimeMillis() - t0, EMBEDDING_DIM);
            return embedding;
        } catch (Exception e) {
            log.error("embedding_inference_failed error={}", e.getMessage());
            return new float[EMBEDDING_DIM];
        }
    }

    private float[] runInference(BertTokenizer.TokenizerOutput tokens) throws Exception {
        long[][] inputIds = {tokens.inputIds()};
        long[][] attentionMask = {tokens.attentionMask()};
        long[][] tokenTypeIds = {tokens.tokenTypeIds()};

        Map<String, OnnxTensor> inputs = new HashMap<>();
        try (OnnxTensor tIds = OnnxTensor.createTensor(ortEnv, inputIds);
             OnnxTensor tMask = OnnxTensor.createTensor(ortEnv, attentionMask);
             OnnxTensor tType = OnnxTensor.createTensor(ortEnv, tokenTypeIds);
             OrtSession.Result result = ortSession.run(
                 Map.of("input_ids", tIds, "attention_mask", tMask, "token_type_ids", tType))) {

            // Output: token_embeddings shape [1, seqLen, 384]
            float[][][] tokenEmbeddings = (float[][][]) result.get(0).getValue();

            // Mean pooling weighted by attention mask
            return meanPool(tokenEmbeddings[0], tokens.attentionMask(), tokens.sequenceLength());
        }
    }

    /** Mean-pool token embeddings over the attended positions, then L2-normalize. */
    private float[] meanPool(float[][] tokenEmbeddings, long[] attentionMask, int seqLen) {
        float[] pooled = new float[EMBEDDING_DIM];
        int attended = 0;

        for (int t = 0; t < seqLen; t++) {
            if (attentionMask[t] == 1L) {
                for (int d = 0; d < EMBEDDING_DIM; d++) {
                    pooled[d] += tokenEmbeddings[t][d];
                }
                attended++;
            }
        }

        if (attended > 0) {
            for (int d = 0; d < EMBEDDING_DIM; d++) {
                pooled[d] /= attended;
            }
        }

        return l2Normalize(pooled);
    }

    private float[] l2Normalize(float[] vec) {
        float norm = 0f;
        for (float v : vec) norm += v * v;
        norm = (float) Math.sqrt(norm);
        if (norm > 0f) {
            for (int i = 0; i < vec.length; i++) vec[i] /= norm;
        }
        return vec;
    }

    /**
     * Format a float[] embedding as the '[f1,f2,...,fn]' string that PostgreSQL's
     * pgvector extension accepts in SQL: `$1::vector`.
     */
    public static String formatVector(float[] vec) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vec[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
