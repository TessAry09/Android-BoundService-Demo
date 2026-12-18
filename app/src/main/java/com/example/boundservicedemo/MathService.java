package com.example.boundservicedemo;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

public class MathService extends Service {
    private static final String TAG = "BoundMathService";
    private static final int DIVISION_SCALE = 12;
    private static final Pattern DECIMAL =
            Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

    public enum Operation {
        ADD("+"), SUBTRACT("−"), MULTIPLY("×"), DIVIDE("÷");

        private final String symbol;

        Operation(String symbol) {
            this.symbol = symbol;
        }
    }

    public static final class Status {
        public final long elapsedSeconds;
        public final int successCount;
        public final String lastExpression;

        private Status(long elapsedSeconds, int successCount, String lastExpression) {
            this.elapsedSeconds = elapsedSeconds;
            this.successCount = successCount;
            this.lastExpression = lastExpression;
        }
    }

    private final LocalBinder binder = new LocalBinder();
    private long createdAt;
    private int successCount;
    private String lastExpression;

    // 本地 Binder 直接返回同进程中的服务实例。
    public final class LocalBinder extends Binder {
        public MathService getService() {
            return MathService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createdAt = SystemClock.elapsedRealtime();
        Log.d(TAG, "onCreate");
    }

    @Override
    public IBinder onBind(Intent intent) {
        Log.d(TAG, "onBind");
        return binder;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.d(TAG, "onUnbind");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "onDestroy");
        super.onDestroy();
    }

    // 解析和运算均在服务内进行，只有成功得到结果后才写入统计。
    public String calculate(String leftInput, String rightInput, Operation operation) {
        String leftText = leftInput.trim();
        String rightText = rightInput.trim();
        if (leftText.isEmpty() || rightText.isEmpty()) {
            throw new IllegalArgumentException(getString(R.string.error_empty));
        }
        BigDecimal left = parseOperand(leftText);
        BigDecimal right = parseOperand(rightText);

        BigDecimal result = switch (operation) {
            case ADD -> left.add(right);
            case SUBTRACT -> left.subtract(right);
            case MULTIPLY -> left.multiply(right);
            case DIVIDE -> divide(left, right);
        };

        lastExpression = format(left) + " " + operation.symbol + " " + format(right)
                + " = " + format(result);
        successCount++;
        Log.d(TAG, "calculate #" + successCount + ": " + lastExpression);
        return lastExpression;
    }

    public Status getStatus() {
        long elapsedSeconds = (SystemClock.elapsedRealtime() - createdAt) / 1000;
        return new Status(elapsedSeconds, successCount, lastExpression);
    }

    private BigDecimal parseOperand(String text) {
        if (!DECIMAL.matcher(text).matches()) {
            throw new IllegalArgumentException(getString(R.string.error_number));
        }
        return new BigDecimal(text);
    }

    private BigDecimal divide(BigDecimal left, BigDecimal right) {
        if (right.signum() == 0) {
            throw new IllegalArgumentException(getString(R.string.error_zero));
        }
        // 有限小数保留精确值，无限小数保留 12 位小数并四舍五入。
        try {
            return left.divide(right);
        } catch (ArithmeticException nonTerminatingDecimal) {
            return left.divide(right, DIVISION_SCALE, RoundingMode.HALF_UP);
        }
    }

    private static String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
