package com.example.crossword.server;

import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CrosswordLoader {
    public static List<Crossword> load(Path path) throws IOException {
        String json = Files.readString(path);
        Type type = new TypeToken<List<Crossword>>() { }.getType();
        List<Crossword> crosswords = new Gson().fromJson(json, type);
        if (crosswords == null || crosswords.size() < 5) {
            throw new IllegalArgumentException("El archivo debe tener al menos cinco crosswords");
        }
        for (Crossword crossword : crosswords) {
            validate(crossword);
        }
        return crosswords;
    }

    public static void validate(Crossword crossword) {
        if (crossword == null || crossword.id == null || crossword.title == null
                || crossword.rows < 4 || crossword.rows > 20
                || crossword.cols < 4 || crossword.cols > 20
                || crossword.words == null || crossword.words.isEmpty()) {
            throw new IllegalArgumentException("Crossword inválido: faltan datos o las dimensiones no están entre 4 y 20");
        }

        Map<String, Character> cells = new HashMap<>();
        for (WordEntry word : crossword.words) {
            if (word.answer == null || word.clue == null || word.answer.length() < 2
                    || word.row < 0 || word.col < 0 || word.direction == null) {
                throw new IllegalArgumentException("Palabra inválida en " + crossword.id);
            }
            word.answer = word.answer.toUpperCase().replace(" ", "");
            boolean across = word.direction.equalsIgnoreCase("ACROSS");
            boolean down = word.direction.equalsIgnoreCase("DOWN");
            if ((!across && !down) || (across && word.col + word.answer.length() > crossword.cols)
                    || (down && word.row + word.answer.length() > crossword.rows)) {
                throw new IllegalArgumentException("Posición/dirección inválida en " + crossword.id);
            }
            word.direction = across ? "ACROSS" : "DOWN";
            for (int i = 0; i < word.answer.length(); i++) {
                int row = word.row + (down ? i : 0);
                int col = word.col + (across ? i : 0);
                String key = row + ":" + col;
                char letter = word.answer.charAt(i);
                if (!Character.isLetter(letter)) {
                    throw new IllegalArgumentException("Las respuestas solo pueden tener letras");
                }
                Character old = cells.putIfAbsent(key, letter);
                if (old != null && old != letter) {
                    throw new IllegalArgumentException("Letras cruzadas no coinciden en " + crossword.id);
                }
            }
        }
    }
}
