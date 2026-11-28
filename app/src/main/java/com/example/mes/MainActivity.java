package com.example.mes;

import android.content.Intent;
import android.os.Bundle;

import com.example.mes.components.CustomDataCard;

public class MainActivity extends BaseActivity {

    private CustomDataCard cardSmtProduction;
    private CustomDataCard cardMiProduction;
    private CustomDataCard cardRmRack;
    private CustomDataCard cardIqcInspection;
    private CustomDataCard cardFgBin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupListeners();
    }

    private void initViews() {
        cardSmtProduction = findViewById(R.id.cardSmtProduction);
        cardMiProduction = findViewById(R.id.cardMiProduction);
        cardRmRack = findViewById(R.id.cardRmRack);
        cardIqcInspection = findViewById(R.id.cardIqcInspection);
        cardFgBin = findViewById(R.id.cardFgBin);
    }

    private void setupListeners() {
        if (cardSmtProduction != null) {
            cardSmtProduction.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, SMT.class);
                startActivity(intent);
            });
        }

        if (cardMiProduction != null) {
            cardMiProduction.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, MI.class);
                startActivity(intent);
            });
        }

        if (cardRmRack != null) {
            cardRmRack.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, RM_rack.class);
                startActivity(intent);
            });
        }

        if (cardIqcInspection != null) {
            cardIqcInspection.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, IQC.class);
                startActivity(intent);
            });
        }

        if (cardFgBin != null) {
            cardFgBin.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, FG_bin.class);
                startActivity(intent);
            });
        }
    }
}