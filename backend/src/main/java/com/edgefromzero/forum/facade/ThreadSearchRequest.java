package com.edgefromzero.forum.facade;

/**
 * What a visitor searches the forum for (CMS-09). FRM-11 adds its filters (category, tag, solved) as further components;
 * {@link ThreadSearch} keeps its name.
 *
 * @param q the visitor's text, trimmed, 2 to 100 characters (checked by the caller)
 */
public record ThreadSearchRequest(String q) {}
