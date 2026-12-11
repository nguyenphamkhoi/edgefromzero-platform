package com.edgefromzero.journal.trade.domain;

/** Where a Trade came from: typed by its owner ({@code MANUAL}) or created by an MT5 report import (JRN-03). */
public enum TradeSource {
    MANUAL,
    IMPORT
}
