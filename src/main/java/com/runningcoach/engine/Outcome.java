package com.runningcoach.engine;

/** A strategy's answer: either a value, or a message explaining to the athlete why there is none. */
public record Outcome<T>(T value, String error) {
	public Outcome {
		if ((value == null) == (error == null)) {
			throw new IllegalArgumentException("An outcome needs exactly one of value or error.");
		}
	}

	public static <T> Outcome<T> accepted(T value) {
		return new Outcome<>(value, null);
	}

	public static <T> Outcome<T> rejected(String error) {
		return new Outcome<>(null, error);
	}
}
