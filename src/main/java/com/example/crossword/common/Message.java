package com.example.crossword.common;

import com.example.crossword.model.Crossword;

public class Message {
    public String type;
    public String text;
    public int player;
    public int seconds;
    public int score;
    public int round;
    public int wordIndex;
    public String answer;
    public Crossword crossword;
    public int[] scores;
    public String[] names;

    public Message() {
    }

    public static Message of(String type) {
        Message message = new Message();
        message.type = type;
        return message;
    }
}
