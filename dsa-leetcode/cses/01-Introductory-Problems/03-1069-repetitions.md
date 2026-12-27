# 03. Repetitions

> **CSES 1069** · [Task page](https://cses.fi/problemset/task/1069)
> **Difficulty** ★☆☆☆☆ · **Pattern** One-pass run-length scan
> **LeetCode cousin** Consecutive Characters (LC 1446) — identical;
> also Max Consecutive Ones (LC 485)
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given a DNA string over the alphabet `{A, C, G, T}`. A
*repetition* is a substring made of one repeated character. Report the
length of the longest such substring.

**Input.** One line: a string of `n` characters.

**Output.** One integer — the length of the longest repetition.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Alphabet | `A`, `C`, `G`, `T` only |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
ATTCGGGA

Output
3
```

The blocks are `A`, `TT`, `C`, `GGG`, `A`. The longest is `GGG`, so
the answer is `3` — the *length*, not the character.

---

## 2. What is really being asked

**Strip the biology.** "DNA sequence" is decoration; the alphabet
being size 4 never matters. What you have is a string and a question
about its maximal blocks of equal characters — this is run-length
encoding with everything but the longest run thrown away.

**The key structural fact: runs do not overlap.** Every position
belongs to exactly one maximal block, so the blocks partition the
string. That is why one left-to-right pass suffices — you never need
to revisit a character to decide which run it belongs to.

**So the question becomes a recurrence on one variable.** Let `cur` be
the length of the run *ending at the current index*. If this character
equals the previous one, the run extends: `cur + 1`. If not, a new run
starts: `1`. Keep the running maximum. That is the whole algorithm.

**At `n = 10⁶` the input size is the real cost.** A million characters
is about 1 MB of text; the arithmetic is trivial, so anything that
makes a second pass over the string — or worse, allocates per
character — is where time goes.

---

## 3. Brute force

**The honest first idea.** "Try every starting position. From each
one, walk forward while the character stays the same, and remember the
longest walk." It is the direct translation of the definition, and it
is correct.

**Cost.** Time `O(n²)` in the worst case, space `O(1)`. The worst case
is not exotic — it is the most natural adversarial input there is, a
string of one repeated letter:

```
input  = "AAAA…A"   (n = 10⁶)
work   = n + (n-1) + … + 1 = n(n+1)/2 ≈ 5·10¹¹ steps
Java   ≈ 10⁸ simple ops/s  ⇒  ~5000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** on an all-identical string every start position walks
to the end of the string, so the work is the triangular number
`n(n+1)/2`, about five hundred billion steps — five thousand seconds
against a one-second limit.

- `n(n+1)/2` — the same Gauss sum derived in file 02

The even worse variant, generating every substring and testing it for
uniformity, is `O(n³)` and not worth writing down.

**Note the shape of the fix.** The brute force recomputes, for each
start, information the previous start already established. That
redundancy — not the loop structure — is what the one-pass scan
removes.

---

## 4. Optimal approach

Walk once. At each index keep the length of the run ending *here*.

```
 index  0  1  2  3  4  5  6  7
 char   A  T  T  C  G  G  G  A
 same?  -  n  y  n  n  y  y  n
 cur    1  1  2  1  1  2  3  1
 best   1  1  2  2  2  2  3  3
                          ▲
                          └── answer 3, at the end of run "GGG"
```

**The steps.**

1. Read the line. If `n = 1` the answer is `1`; the loop below
   produces that for free because `best` starts at `1`.
2. For `i` from `1` to `n − 1`: if `s[i] == s[i-1]` then `cur++`,
   else `cur = 1`.
3. Update `best = max(best, cur)` *inside* the loop, every iteration.
4. Print `best`.

**Invariant.** After processing index `i`, `cur` is the length of the
maximal block of equal characters that ends exactly at `i`, and `best`
is the longest block contained in the prefix `s[0..i]`.

**Why updating `best` inside the loop matters.** The alternative shape
— "detect the end of a run, then compare" — silently drops the final
run, because the string ends without a mismatch to trigger the
comparison. Updating every step makes the last run no different from
any other and removes the off-by-one entirely.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        String s = br.readLine().trim();
        int n = s.length();

        int best = 1;   // n >= 1, so some run of length 1 exists
        int cur = 1;
        for (int i = 1; i < n; i++) {
            // extend the current run, or start a fresh one
            cur = (s.charAt(i) == s.charAt(i - 1)) ? cur + 1 : 1;
            if (cur > best) best = cur;
        }

        System.out.println(best);
    }
}
```

If you want the last drop of speed, hoist the string into a `char[]`
once with `toCharArray()` and index that; it removes a method call per
character at the cost of one extra 2 MB array.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All substrings | `O(n³)` | `O(1)` | Hopeless |
| Walk from each start | `O(n²)` | `O(1)` | TLE (~5000 s) |
| One-pass run length | `O(n)` | `O(1)` | **Accepted**, ~10 ms |

Space excludes the input string itself, which is `O(n)` no matter what
you do.

---

## 7. Gotchas

- **Initialise `best` to `1`, not `0`.** The constraint is `n ≥ 1`, so
  there is always a run of at least one character. Starting at `0`
  only shows up if you also write the loop from `i = 0`, and then the
  two bugs mask each other until they do not.
- **The last run is the classic off-by-one.** Any version that only
  compares when the character *changes* must repeat the comparison
  after the loop. Update inside the loop instead and the case
  disappears.
- **`trim()` the line.** A trailing `\r` or space would otherwise
  count as its own character — harmless here, but the same habit
  saves you on problems where the alphabet matters.
- **Print the length, not the character.** The answer to the sample is
  `3`, not `G` or `GGG`.
- **Do not use `s.split()` or regex.** Splitting a 10⁶-character
  string into run tokens allocates a large object graph for
  information you throw away immediately.
- **`Scanner.nextLine()` on 1 MB** is toolkit trap 1; `BufferedReader`
  reads the whole line in a couple of buffered chunks.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can name the invariant
  without prompting. "`cur` is the length of the run ending at `i`" is
  a one-line proof of correctness, and it is the same sentence you
  will write for Kadane's algorithm, for the longest increasing run,
  and for every other "best suffix-anchored quantity" scan.
- **The follow-up they ask next.** "Now allow at most `k` mismatches
  inside the block." That converts the scan into a sliding window with
  a mismatch counter — LC 424, Longest Repeating Character
  Replacement. The one-pass scan is the `k = 0` case of it.
- **The streaming follow-up.** "The string does not fit in memory."
  The algorithm is already streaming: it touches each character once
  and keeps two integers, so it works unchanged over a byte stream.
  Say that — `O(1)` working memory is a selling point.
- **Where the pattern transfers.** LC 485, LC 1446, LC 1493, and the
  compression half of run-length encoding.
