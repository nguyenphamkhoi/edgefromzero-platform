package com.edgefromzero.forum.subscription.domain;

/**
 * How much a Member hears about a Thread or a Category (GLOSSARY "Watch level"): {@code WATCHING} is told of every
 * Reply, {@code NORMAL} only of what names them (a Mention), {@code MUTED} of nothing about it. Not a Mute (a Sanction).
 */
public enum WatchLevel {
    WATCHING,
    NORMAL,
    MUTED
}
