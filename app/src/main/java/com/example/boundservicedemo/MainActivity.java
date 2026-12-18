package com.example.boundservicedemo;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.Random;

public class MainActivity extends Activity {
    private enum ConnectionState { IDLE, BINDING, CONNECTED, INTERRUPTED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            if (visible && service != null) {
                refreshStatus();
                handler.postDelayed(this, 1000);
            }
        }
    };

    // 系统注册的连接和回调取得的服务实例分别保存。
    private ServiceConnection connection;
    private MathService service;
    private ConnectionState state = ConnectionState.IDLE;
    private boolean visible;

    private Button bindButton;
    private Button unbindButton;
    private TextView connectionView;
    private EditText leftInput;
    private EditText rightInput;
    private RadioGroup operations;
    private TextView feedbackLabel;
    private TextView feedback;
    private TextView elapsedView;
    private TextView countView;
    private TextView lastView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindButton = findViewById(R.id.bind_service);
        unbindButton = findViewById(R.id.unbind_service);
        connectionView = findViewById(R.id.connection_state);
        leftInput = findViewById(R.id.left_input);
        rightInput = findViewById(R.id.right_input);
        operations = findViewById(R.id.operations);
        feedbackLabel = findViewById(R.id.feedback_label);
        feedback = findViewById(R.id.feedback);
        elapsedView = findViewById(R.id.elapsed);
        countView = findViewById(R.id.success_count);
        lastView = findViewById(R.id.last_expression);

        // 使用带负号和小数点的键盘，保留粘贴内容供服务统一校验。
        int keyboard = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        leftInput.setRawInputType(keyboard);
        rightInput.setRawInputType(keyboard);

        bindButton.setOnClickListener(view -> bindMathService());
        unbindButton.setOnClickListener(view -> {
            releaseConnection();
            showConnection(ConnectionState.IDLE);
            resetFeedback();
        });
        findViewById(R.id.random_values).setOnClickListener(view -> {
            leftInput.setText(String.valueOf(random.nextInt(101)));
            rightInput.setText(String.valueOf(random.nextInt(101)));
            hideKeyboard();
            resetFeedback();
        });
        findViewById(R.id.clear_inputs).setOnClickListener(view -> {
            leftInput.setText("");
            rightInput.setText("");
            hideKeyboard();
            resetFeedback();
        });
        findViewById(R.id.calculate).setOnClickListener(view -> calculate());
        showConnection(ConnectionState.IDLE);
    }

    private void bindMathService() {
        if (connection != null) {
            return;
        }
        resetFeedback();
        showConnection(ConnectionState.BINDING);
        Intent intent = new Intent(this, MathService.class);
        connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                if (connection != this) {
                    return;
                }
                service = ((MathService.LocalBinder) binder).getService();
                showConnection(ConnectionState.CONNECTED);
                startStatusRefresh();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                connectionLost(this, R.string.error_disconnected);
            }

            @Override
            public void onBindingDied(ComponentName name) {
                connectionLost(this, R.string.error_disconnected);
            }

            @Override
            public void onNullBinding(ComponentName name) {
                connectionLost(this, R.string.error_bind);
            }
        };
        try {
            if (!bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
                connectionLost(connection, R.string.error_bind);
            }
        } catch (SecurityException error) {
            Log.w("BoundMathActivity", "bindService", error);
            connectionLost(connection, R.string.error_bind);
        }
    }

    private void connectionLost(ServiceConnection source, int message) {
        if (connection == source) {
            releaseConnection();
            showConnection(ConnectionState.INTERRUPTED);
            showError(getString(message));
        }
    }

    private void releaseConnection() {
        handler.removeCallbacks(statusTick);
        service = null;
        ServiceConnection previous = connection;
        connection = null;
        if (previous != null) {
            // 主动解绑没有断开回调，调用方立即更新界面。
            unbindService(previous);
        }
    }

    private void showConnection(ConnectionState newState) {
        state = newState;
        int label = switch (state) {
            case IDLE -> R.string.state_idle;
            case BINDING -> R.string.state_binding;
            case CONNECTED -> R.string.state_connected;
            case INTERRUPTED -> R.string.state_interrupted;
        };
        int badge = switch (state) {
            case IDLE -> R.color.badge_idle;
            case BINDING -> R.color.accent_soft;
            case CONNECTED -> R.color.success_soft;
            case INTERRUPTED -> R.color.error_soft;
        };
        int ink = switch (state) {
            case IDLE -> R.color.text_muted;
            case BINDING -> R.color.accent;
            case CONNECTED -> R.color.success;
            case INTERRUPTED -> R.color.error;
        };
        connectionView.setText(label);
        connectionView.setTextColor(getColor(ink));
        connectionView.setBackgroundTintList(ColorStateList.valueOf(getColor(badge)));
        boolean canUnbind = state == ConnectionState.CONNECTED || state == ConnectionState.BINDING;
        bindButton.setEnabled(!canUnbind);
        unbindButton.setEnabled(canUnbind);
        refreshStatus();
    }

    private void calculate() {
        hideKeyboard();
        if (service == null) {
            showError(getString(state == ConnectionState.BINDING
                    ? R.string.error_binding : R.string.error_unbound));
            return;
        }

        int selected = operations.getCheckedRadioButtonId();
        MathService.Operation operation = MathService.Operation.ADD;
        if (selected == R.id.subtract) {
            operation = MathService.Operation.SUBTRACT;
        } else if (selected == R.id.multiply) {
            operation = MathService.Operation.MULTIPLY;
        } else if (selected == R.id.divide) {
            operation = MathService.Operation.DIVIDE;
        }

        try {
            String expression = service.calculate(leftInput.getText().toString(),
                    rightInput.getText().toString(), operation);
            showFeedback(R.string.result_label, expression, R.color.accent, R.color.accent_soft);
            refreshStatus();
        } catch (IllegalArgumentException error) {
            showError(error.getMessage());
        }
    }

    private void resetFeedback() {
        showFeedback(R.string.result_label, getString(R.string.result_empty),
                R.color.text_muted, R.color.field);
    }

    private void showError(String message) {
        showFeedback(R.string.error_label, message, R.color.error, R.color.error_soft);
    }

    private void showFeedback(int label, String message, int ink, int fill) {
        feedbackLabel.setText(label);
        feedbackLabel.setTextColor(getColor(ink));
        feedback.setText(message);
        feedback.setTextColor(getColor(ink));
        findViewById(R.id.feedback_panel).setBackgroundTintList(
                ColorStateList.valueOf(getColor(fill)));
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused instanceof EditText) {
            getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
    }

    private void refreshStatus() {
        if (service == null) {
            elapsedView.setText(R.string.unavailable_value);
            countView.setText(R.string.unavailable_value);
            lastView.setText(R.string.service_unavailable);
            return;
        }

        // 每次从服务读取同一份快照，界面不自行累加时间或次数。
        MathService.Status status = service.getStatus();
        long seconds = status.elapsedSeconds;
        elapsedView.setText(getString(R.string.elapsed_format,
                seconds / 3600, seconds / 60 % 60, seconds % 60));
        countView.setText(getString(R.string.count_format, status.successCount));
        lastView.setText(status.lastExpression == null
                ? getString(R.string.last_empty) : status.lastExpression);
    }

    private void startStatusRefresh() {
        handler.removeCallbacks(statusTick);
        if (visible && service != null) {
            handler.postDelayed(statusTick, 1000);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        refreshStatus();
        startStatusRefresh();
    }

    @Override
    protected void onStop() {
        visible = false;
        handler.removeCallbacks(statusTick);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        releaseConnection();
        super.onDestroy();
    }
}
