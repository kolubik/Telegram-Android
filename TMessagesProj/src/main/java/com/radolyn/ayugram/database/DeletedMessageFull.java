package com.radolyn.ayugram.database;

import java.util.ArrayList;
import java.util.List;

/** A deleted message with its reactions. */
public class DeletedMessageFull {
    public DeletedMessage message;
    public List<DeletedMessageReaction> reactions = new ArrayList<>();
}
