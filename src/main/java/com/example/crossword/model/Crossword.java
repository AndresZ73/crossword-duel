package com.example.crossword.model;

import java.util.List;

// Field names match the JSON keys so Gson can load and send crossword data directly.
public class Crossword {
    public String id;
    public String title;
    public int rows;
    public int cols;
    public List<WordEntry> words;
}
