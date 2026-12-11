package com.edgefromzero.journal.image.domain;

/** The link is not a TradingView snapshot link; answered as {@code 400 TRADINGVIEW_LINK_INVALID}. */
public class TradingViewLinkInvalidException extends RuntimeException {

    public TradingViewLinkInvalidException() {
        super("Only TradingView snapshot links (https://www.tradingview.com/x/<id>/) can be added.");
    }
}
