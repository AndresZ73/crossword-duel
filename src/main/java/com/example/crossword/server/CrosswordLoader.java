package com.example.crossword.server;

import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;
import com.google.gson.Gson;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class CrosswordLoader {
    // Loads every JSON puzzle, validates each one, and requires enough for a match and tiebreaker.
    public static List<Crossword> loadAll(Path directory) throws IOException {
        List<Crossword> crosswords = new ArrayList<>();
        Gson gson = new Gson();

        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                Crossword crossword = gson.fromJson(Files.readString(file), Crossword.class);
                validate(crossword);
                crosswords.add(crossword);
            }
        }

        // Five files provide three starting rounds and unused puzzles for a tiebreaker.
        if (crosswords.size() < 5) {
            throw new IllegalArgumentException("The crossword folder must contain at least five JSON files");
        }
        return crosswords;
    }

    // Checks dimensions and word bounds before using grid cells to verify crossing letters.
    private static void validate(Crossword crossword) {
        if (crossword == null || crossword.id == null || crossword.title == null
                || crossword.rows < 4 || crossword.rows > 20
                || crossword.cols < 4 || crossword.cols > 20
                || crossword.words == null || crossword.words.isEmpty()) {
            throw new IllegalArgumentException("Invalid crossword: missing data or dimensions must be between 4 and 20");
        }

        // Shared cells must contain the same letter in both crossing words.
        char[][] cells = new char[crossword.rows][crossword.cols];
        for (WordEntry word : crossword.words) {
            if (word.answer == null || word.clue == null
                    || word.row < 0 || word.col < 0 || word.direction == null) {
                throw new IllegalArgumentException("Invalid word in " + crossword.id);
            }
            // Normalize answers so client input compares the same regardless of case or spaces.
            word.answer = word.answer.toUpperCase().replace(" ", "");
            if (word.answer.length() < 2) {
                throw new IllegalArgumentException("Invalid word in " + crossword.id);
            }
            boolean across = word.direction.equalsIgnoreCase("ACROSS");
            boolean down = word.direction.equalsIgnoreCase("DOWN");
            if ((!across && !down) || word.row >= crossword.rows || word.col >= crossword.cols
                    || (across && word.col + word.answer.length() > crossword.cols)
                    || (down && word.row + word.answer.length() > crossword.rows)) {
                throw new IllegalArgumentException("Invalid position or direction in " + crossword.id);
            }
            word.direction = across ? "ACROSS" : "DOWN";
            for (int i = 0; i < word.answer.length(); i++) {
                int row = word.row + (down ? i : 0);
                int col = word.col + (across ? i : 0);
                char letter = word.answer.charAt(i);
                // The grid accepts one letter per cell, so punctuation is not supported.
                if (!Character.isLetter(letter)) {
                    throw new IllegalArgumentException("Answers can only contain letters");
                }
                if (cells[row][col] != 0 && cells[row][col] != letter) {
                    throw new IllegalArgumentException("Crossing letters do not match in " + crossword.id);
                }
                cells[row][col] = letter;
            }
        }
    }
}
