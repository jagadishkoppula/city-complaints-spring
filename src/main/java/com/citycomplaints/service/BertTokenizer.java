package com.citycomplaints.service;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Simplified BERT WordPiece tokenizer for all-MiniLM-L6-v2.
 *
 * Requires vocab.txt from the model repository (bert-base-uncased vocabulary,
 * 30 522 tokens). Download from HuggingFace:
 *   https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/main/vocab.txt
 *
 * Algorithm:
 *   1. Lowercase and clean the input text.
 *   2. Split on whitespace and punctuation into "basic" tokens.
 *   3. Apply WordPiece: greedily find the longest vocab prefix; remaining
 *      sub-strings get a "##" prefix (continuation marker).
 *   4. Prepend [CLS] (id=101), append [SEP] (id=102), pad to maxLength.
 */
public class BertTokenizer {

    private static final Logger log = LoggerFactory.getLogger(BertTokenizer.class);

    private static final int CLS_TOKEN = 101;
    private static final int SEP_TOKEN = 102;
    private static final int UNK_TOKEN = 100;
    private static final int MAX_LENGTH = 128;

    private final Map<String, Integer> vocab = new HashMap<>();

    public void loadVocab(String vocabPath) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(vocabPath))) {
            String line;
            int idx = 0;
            while ((line = reader.readLine()) != null) {
                vocab.put(line.trim(), idx++);
            }
        }
        log.info("bert_tokenizer_loaded vocab_size={} path={}", vocab.size(), vocabPath);
    }

    public boolean isLoaded() {
        return !vocab.isEmpty();
    }

    /**
     * Tokenize text and return padded/truncated token IDs, attention mask,
     * and token type IDs — the three tensors required by BERT-family models.
     */
    public TokenizerOutput tokenize(String text) {
        List<Integer> tokenIds = new ArrayList<>();
        tokenIds.add(CLS_TOKEN);

        for (String word : basicTokenize(text)) {
            List<Integer> wordTokens = wordPiece(word);
            // Truncate: leave room for [SEP]
            if (tokenIds.size() + wordTokens.size() >= MAX_LENGTH) {
                break;
            }
            tokenIds.addAll(wordTokens);
        }
        tokenIds.add(SEP_TOKEN);

        int seqLen = tokenIds.size();
        long[] inputIds = new long[MAX_LENGTH];
        long[] attentionMask = new long[MAX_LENGTH];
        long[] tokenTypeIds = new long[MAX_LENGTH];  // all zeros for single-segment

        for (int i = 0; i < seqLen; i++) {
            inputIds[i] = tokenIds.get(i);
            attentionMask[i] = 1L;
        }
        // Positions beyond seqLen stay 0 (padding) with attentionMask = 0

        return new TokenizerOutput(inputIds, attentionMask, tokenTypeIds, seqLen);
    }

    /** Basic whitespace + punctuation splitting, lowercase. */
    private List<String> basicTokenize(String text) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (char c : text.toLowerCase().toCharArray()) {
            if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else if (isPunctuation(c)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                tokens.add(String.valueOf(c));
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    /** Greedy WordPiece: longest-prefix match from vocab. */
    private List<Integer> wordPiece(String word) {
        List<Integer> ids = new ArrayList<>();
        int start = 0;
        while (start < word.length()) {
            int end = word.length();
            boolean found = false;
            while (start < end) {
                String sub = (start == 0) ? word.substring(0, end) : "##" + word.substring(start, end);
                if (vocab.containsKey(sub)) {
                    ids.add(vocab.get(sub));
                    start = end;
                    found = true;
                    break;
                }
                end--;
            }
            if (!found) {
                ids.add(UNK_TOKEN);
                break;
            }
        }
        return ids;
    }

    private static boolean isPunctuation(char c) {
        return (c >= 33 && c <= 47) || (c >= 58 && c <= 64)
            || (c >= 91 && c <= 96) || (c >= 123 && c <= 126);
    }

    public record TokenizerOutput(
        long[] inputIds,
        long[] attentionMask,
        long[] tokenTypeIds,
        int sequenceLength
    ) {}
}
