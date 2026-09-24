package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

/** 벡터 둘이 얼마나 같은 쪽을 보는지. 선별 관문과 대상 찾기가 같은 자를 쓴다. */
final class CosineSimilarity {

    private CosineSimilarity() {}

    /**
     * 길이가 다르면 비교하지 않고 {@code -1}이다. 모델이 바뀌어 차원이 달라진 벡터가 섞였다는 뜻이고,
     * 앞쪽만 잘라 재면 뜻 없는 수가 나온다.
     */
    static float between(List<Float> left, List<Float> right) {
        if (left == null || right == null || left.size() != right.size() || left.isEmpty()) {
            return -1f;
        }
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int i = 0; i < left.size(); i++) {
            double l = left.get(i);
            double r = right.get(i);
            dot += l * r;
            leftNorm += l * l;
            rightNorm += r * r;
        }
        if (leftNorm == 0 || rightNorm == 0) {
            return -1f;
        }
        return (float) (dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm)));
    }

    /** 저장된 벡터(배열)와 견준다. 규칙은 위와 같다. */
    static float between(List<Float> left, float[] right) {
        if (left == null || right == null || left.size() != right.length || left.isEmpty()) {
            return -1f;
        }
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int i = 0; i < right.length; i++) {
            double l = left.get(i);
            double r = right[i];
            dot += l * r;
            leftNorm += l * l;
            rightNorm += r * r;
        }
        if (leftNorm == 0 || rightNorm == 0) {
            return -1f;
        }
        return (float) (dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm)));
    }
}
