// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! Where heard words begin and end, against where the voice detector says
//! the speech is.
//!
//! `settle` is adapted from Concat 2f09362e (`concat-speech/src/words.rs`,
//! Jareer Abdullah, AGPL-3.0-or-later). `close_at_speech` is CapCraft BR's:
//! with DTW, whisper times each word at one moment, and the word's end is
//! drawn from the next word and the speech span it is in.

use crate::transcribe::Word;

/// The furthest a word's start is moved on to where its speech begins:
/// further than this, the voice detector missed a quiet word, and the
/// recogniser's time stands.
const MOST_LATER: f64 = 0.40;
/// The least a word moved on is held before the next may start, and the
/// most of its own heard length it keeps.
const LEAST_HELD: f64 = 0.02;
const KEEP_MOVED: f64 = 0.12;
/// The longest a single word stays lit when nothing else ends it.
const LONGEST_WORD: f64 = 1.2;

/// The words heard before a stretch of `speech` begins, in the quiet
/// before it, moved on to where it does. A recogniser is sure of a word
/// early after a pause, and the caption came up ahead of the voice. A
/// word moved more than [`MOST_LATER`] keeps its time - the detector
/// missed it. A word moved on keeps up to [`KEEP_MOVED`] of its heard
/// length before the next starts; the one before never runs past it.
/// `speech` is in order, in the words' seconds; with none, nothing moves.
pub fn settle(words: &mut [Word], speech: &[(f64, f64)]) {
    let mut gap_from = f64::NEG_INFINITY;
    let mut index = 0;
    for &(from, to) in speech {
        while index < words.len() && words[index].start < gap_from {
            index += 1;
        }
        let mut floor = from;
        while index < words.len() && words[index].start < from {
            let word = &mut words[index];
            if from - word.start > MOST_LATER {
                index += 1;
                continue;
            }
            let held = (word.end - word.start).clamp(LEAST_HELD, KEEP_MOVED);
            word.start = floor;
            word.end = word.end.max(floor + held);
            floor += held;
            index += 1;
        }
        // A word heard early in the stretch is not pushed past one moved.
        while index < words.len() && words[index].start < floor {
            let word = &mut words[index];
            word.start = floor;
            word.end = word.end.max(floor + LEAST_HELD);
            floor += LEAST_HELD;
            index += 1;
        }
        gap_from = to;
    }
    for index in 1..words.len() {
        let next = words[index].start;
        let word = &mut words[index - 1];
        word.end = word.end.min(next).max(word.start);
    }
}

/// The most a character of a word is given when tied words are spread out,
/// seconds: about a quick speaker's pace, so a tie before a pause does not
/// stretch across the silence.
const MOST_PER_CHARACTER: f64 = 0.08;

/// Words DTW put at the same moment, one after the other. Whisper's base
/// model often lands a short word on the next ("da ciência" both at 3.06 s
/// in FLEURS pt-BR), and the last word of a line on the line's end; a line
/// with a tie did not read as ordered and was shared out by guess, losing
/// every measured time in it. Each run of tied words now shares the time up
/// to the next word (or `line_end`) by length, at most
/// [`MOST_PER_CHARACTER`] a character; a last word at `line_end` joins the
/// word before it. Ends are left to [`close_at_speech`], at least the start.
pub fn untie(words: &mut [Word], line_end: f64) {
    let count = words.len();
    if count >= 2 && words[count - 1].start >= line_end {
        words[count - 1].start = words[count - 2].start;
    }
    let mut first = 0;
    while first < count {
        let at = words[first].start;
        let mut last = first;
        while last + 1 < count && (words[last + 1].start - at).abs() < 1e-6 {
            last += 1;
        }
        if last > first {
            let next = words.get(last + 1).map_or(line_end, |word| word.start);
            let weights: Vec<f64> = words[first..=last]
                .iter()
                .map(|word| word.text.chars().filter(|c| c.is_alphanumeric()).count().max(1) as f64)
                .collect();
            let total: f64 = weights.iter().sum();
            let span = (next - at).min(total * MOST_PER_CHARACTER);
            if span > 1e-6 {
                let mut gone = 0.0;
                for (word, weight) in words[first..=last].iter_mut().zip(&weights) {
                    word.start = at + span * gone / total;
                    gone += weight;
                }
            }
        }
        first = last + 1;
    }
    for word in words.iter_mut() {
        word.end = word.end.max(word.start);
    }
}

/// The furthest the first word of a stretch of speech is brought back to
/// where the stretch begins: further than this, the stretch began with
/// something else (a breath, a word of the line before), and DTW stands.
const MOST_EARLIER: f64 = 0.40;

/// The first word heard in each stretch of `speech`, when DTW timed it up
/// to [`MOST_EARLIER`] after the stretch begins, starts with it. The
/// mirror of [`settle`]: whisper's base model puts a short opening word
/// ("A principal", "O maior" in FLEURS pt-BR) on the word after it, 0.14 to
/// 0.33 s after the voice. Never before `line_start`, so a line does not
/// reach into the one before. Ends are left to [`close_at_speech`].
pub fn lead_in(words: &mut [Word], line_start: f64, speech: &[(f64, f64)]) {
    for &(from, to) in speech {
        let begin = from.max(line_start);
        let Some(word) = words.iter_mut().find(|word| word.start >= begin - 1e-6 && word.start < to) else {
            continue;
        };
        let late = word.start - begin;
        if late > 1e-6 && late <= MOST_EARLIER {
            word.start = begin;
        }
    }
    for word in words.iter_mut() {
        word.end = word.end.max(word.start);
    }
}

/// Ends for words timed at a single moment each (DTW): a word lasts until
/// the next begins, but never across a pause the voice detector heard -
/// it ends with its stretch of speech - and never longer than
/// [`LONGEST_WORD`]. The last ends by `line_end` at the latest. Without a
/// detector, only the next word and the longest hold apply.
pub fn close_at_speech(words: &mut [Word], line_end: f64, speech: &[(f64, f64)]) {
    for index in 0..words.len() {
        let next = words.get(index + 1).map_or(line_end, |word| word.start);
        let word = &mut words[index];
        let stretch_end = speech
            .iter()
            .find(|(from, to)| *from <= word.start + 1e-6 && word.start < *to)
            .map_or(f64::INFINITY, |&(_, to)| to);
        let mut end = next.min(stretch_end).min(word.start + LONGEST_WORD).min(line_end);
        if end <= word.start {
            // A word at a stretch's very end still shows for a moment.
            end = (word.start + LEAST_HELD * 4.0).min(next).min(line_end).max(word.start);
        }
        word.end = end;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn heard(start: f64, end: f64) -> Word {
        Word {
            start,
            end,
            text: "word".into(),
            confidence: 1.0,
            keyword: false,
        }
    }

    fn near(a: f64, b: f64) -> bool {
        (a - b).abs() < 1e-9
    }

    /// Heard 0.3 s before its speech begins, a word starts with it, keeps
    /// some of its length, and the next early word starts after it; a word
    /// a second before any speech was missed by the detector and stays.
    #[test]
    fn a_word_heard_in_the_quiet_starts_where_the_speech_does() {
        let mut words = vec![
            heard(1.0, 1.4),
            heard(1.5, 1.9),
            heard(4.0, 4.24),
            heard(4.29, 4.5),
            heard(4.6, 4.9),
            heard(8.0, 8.3),
        ];
        settle(&mut words, &[(1.0, 2.0), (4.3, 5.0), (9.0, 10.0)]);
        let times: Vec<(f64, f64)> = words.iter().map(|w| (w.start, w.end)).collect();
        assert!(near(times[0].0, 1.0) && near(times[1].0, 1.5), "{times:?}");
        assert!(near(times[2].0, 4.3), "moved on to the speech: {times:?}");
        assert!(near(times[2].1, 4.42), "keeps its first 0.12 s: {times:?}");
        assert!(near(times[3].0, 4.42), "the next waits for it: {times:?}");
        assert!(near(times[4].0, 4.6), "{times:?}");
        assert!(near(times[5].0, 8.0), "too far before the speech: {times:?}");
        assert!(words.windows(2).all(|pair| pair[0].end <= pair[1].start));
    }

    /// The word before a pause ends with its speech, not when the next
    /// word after the pause begins; inside a stretch a word runs on to the
    /// next; a lone word is held at most LONGEST_WORD.
    #[test]
    fn a_word_before_a_pause_ends_with_its_speech() {
        let mut words = vec![heard(1.0, 1.0), heard(1.3, 1.3), heard(3.0, 3.0), heard(6.0, 6.0)];
        close_at_speech(&mut words, 9.0, &[(0.9, 1.6), (2.9, 3.4), (5.9, 9.0)]);
        let ends: Vec<f64> = words.iter().map(|w| w.end).collect();
        assert!(near(ends[0], 1.3), "{ends:?}");
        assert!(near(ends[1], 1.6), "ends with its stretch, not at 3.0: {ends:?}");
        assert!(near(ends[2], 3.4), "{ends:?}");
        assert!(near(ends[3], 7.2), "held at most 1.2 s: {ends:?}");
    }

    #[test]
    fn tied_words_share_the_time_to_the_next_by_length() {
        let mut words = vec![heard(3.0, 3.0), heard(3.0, 3.0), heard(3.4, 3.4)];
        words[0].text = "da".into();
        words[1].text = "ciência,".into();
        untie(&mut words, 5.0);
        // "da" 2 characters, "ciência" 7: 9 in all, 0.4 s to the next.
        assert!(near(words[0].start, 3.0) && near(words[1].start, 3.0 + 0.4 * 2.0 / 9.0), "{words:?}");
        assert!(near(words[2].start, 3.4));
    }

    #[test]
    fn a_tie_before_a_pause_does_not_reach_across_it() {
        let mut words = vec![heard(1.0, 1.0), heard(1.0, 1.0), heard(4.0, 4.0)];
        untie(&mut words, 5.0);
        // "word" twice: 8 characters, at most 0.64 s, shared 4 and 4.
        assert!(near(words[1].start, 1.32), "{words:?}");
    }

    #[test]
    fn a_last_word_at_the_line_end_joins_the_one_before() {
        let mut words = vec![heard(4.7, 4.7), heard(5.0, 5.0)];
        untie(&mut words, 5.0);
        assert!(near(words[0].start, 4.7) && near(words[1].start, 4.85), "{words:?}");
        assert!(words[1].end >= words[1].start);
    }

    /// "A" heard 0.33 s into its stretch starts with it; the word after is
    /// left; a first word 0.6 s in stays (the stretch began with something
    /// else); a stretch before the line starts at the line.
    #[test]
    fn a_late_first_word_starts_with_its_speech() {
        let mut words = vec![heard(1.14, 1.14), heard(1.22, 1.22), heard(3.6, 3.6), heard(6.2, 6.2)];
        lead_in(&mut words, 0.67, &[(0.81, 2.5), (3.0, 4.0), (5.0, 7.0)]);
        let starts: Vec<f64> = words.iter().map(|w| w.start).collect();
        assert!(near(starts[0], 0.81) && near(starts[1], 1.22), "{starts:?}");
        assert!(near(starts[2], 3.6), "0.6 s in, too far: {starts:?}");
        assert!(near(starts[3], 6.2), "{starts:?}");
        let mut line = vec![heard(2.2, 2.2), heard(2.6, 2.6)];
        lead_in(&mut line, 2.0, &[(1.5, 3.0)]);
        assert!(near(line[0].start, 2.0), "not before the line: {line:?}");
    }

    #[test]
    fn without_a_detector_words_run_to_the_next() {
        let mut words = vec![heard(0.5, 0.5), heard(0.9, 0.9)];
        close_at_speech(&mut words, 1.4, &[]);
        assert!(near(words[0].end, 0.9) && near(words[1].end, 1.4));
    }
}
