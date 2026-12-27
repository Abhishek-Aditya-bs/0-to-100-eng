# 12. Palindrome Reorder

> **CSES 1755** · [Task page](https://cses.fi/problemset/task/1755)
> **Difficulty** ★★☆☆☆ · **Pattern** Frequency parity, mirrored fill
> **LeetCode cousin** Palindrome Permutation II — LC 267
> **Harness** BufferedReader is fine

## 1. The problem

Given a string of uppercase letters, rearrange its letters into a
palindrome. Any valid rearrangement is accepted. If no arrangement is
a palindrome, say so.

**Input.** One line: a string of length `n` over `A`–`Z`.

**Output.** A palindrome built from exactly the same multiset of
characters, or the literal text `NO SOLUTION`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Alphabet | `A`–`Z`, 26 symbols |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
AAAACACBA

Output:
AACABACAA
```

The input holds `A×6, C×2, B×1`. The sample output uses exactly those
nine letters and reads the same in both directions. Any other valid
palindrome — `AAACBCAAA`, for instance — is equally accepted.

## 2. What is really being asked

**A palindrome is a mirror, and a mirror pairs letters up.** Position
`i` must hold the same character as position `n − 1 − i`. Every
character therefore appears in twos, with exactly one possible
exception: if `n` is odd, the middle index is its own mirror and sits
alone.

**So the input string itself is irrelevant — only its letter counts
matter.** Reordering is unrestricted, so the answer depends on nothing
but the multiset. That collapses a `10⁶`-character string to 26
integers before any real work starts.

**Feasibility is a parity statement.** At most one letter may have an
odd count, because each odd count needs its own unpaired slot and
there is only one such slot. Everything else follows mechanically:
lay the pairs out from both ends inward and drop the leftover letter
in the centre.

## 3. Brute force

**The honest first idea.** Generate every permutation of the string,
test each one with a two-pointer palindrome check, print the first
that passes.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n = 12   ⇒  12! ≈ 4.8·10⁸ permutations
n = 10⁶  ⇒  (10⁶)! — more permutations than atoms in the universe
Java does ~10⁸ simple ops/s  ⇒  dead at n ≈ 11  ⇒  TLE
```

**A second, much more tempting wrong turn.** Sort the string, then
repeatedly take the first character, find its partner by scanning, and
place both. Correct, but the scan is linear each time:

```
n = 10⁶  ⇒  ~n²/4 = 2.5·10¹¹ character comparisons
Java does ~10⁸ simple ops/s  ⇒  ~2500 s  ⇒  TLE (limit 1.00 s)
```

The trap is that both versions *look* like they are "using the
structure". Neither notices that the alphabet has only 26 letters, and
that is the observation the problem is actually testing.

## 4. Optimal approach

**Step one: count, do not sort.** One pass builds `int[26]`. From that
array alone you can decide feasibility and construct the answer.

**The parity rule.**

```
odd = number of letters c with cnt[c] odd

odd = 0  →  n is even, palindrome exists  (pure mirror)
odd = 1  →  n is odd,  palindrome exists  (that letter sits centre)
odd ≥ 2  →  impossible → print NO SOLUTION
```

**Read it as:** a palindrome has exactly one self-mirrored position,
so it can absorb at most one letter with an odd count.

- `cnt[c]` — how many times letter `c` occurs in the input
- "odd" here means `cnt[c] % 2 == 1`

**Step two: fill from both ends inward.** Walk the alphabet in order
`A…Z`; for each letter place `cnt[c] / 2` copies at the left cursor
and the same number at the right cursor. Because both cursors move in
lockstep, the array is a palindrome by construction — you never have
to check it.

**Worked trace — `AAAACACBA`, counts `A:6 B:1 C:2`, one odd → OK:**

```
        left →                    ← right
      ┌───┬───┬───┬───┬───┬───┬───┬───┬───┐
      │ A │ A │ A │ C │ · │ C │ A │ A │ A │
      └───┴───┴───┴───┴───┴───┴───┴───┴───┘
        0   1   2   3   4   5   6   7   8

  step 1: A at 0 and 8      A has 6/2 = 3 pairs
  step 2: A at 1 and 7
  step 3: A at 2 and 6
  step 4: C at 3 and 5      C has 2/2 = 1 pair
  step 5: left == right == 4 → drop the lone B in the centre
```

Result `AAACBCAAA` — a different string from the sample output, and
equally correct, because the judge accepts any valid palindrome.

**The steps.**

1. Read the line, count letters into `int[26]`.
2. Count how many entries are odd; if `≥ 2`, print `NO SOLUTION`.
3. Allocate `char[n]`; set `left = 0`, `right = n − 1`.
4. For each letter `c` in `A…Z`, write `cnt[c] / 2` copies at
   `out[left++]` and `out[right--]`.
5. If one count was odd, write that letter at `out[left]` — by then
   `left == right`, the single centre slot.
6. Print the array in one call.

**Invariant.** After every pair placement, `out[0…left−1]` is the
exact reverse of `out[right+1…n−1]`, and the untouched middle region
`out[left…right]` still holds exactly the unplaced letters. When the
region shrinks to nothing (or one cell), the whole array is a
palindrome.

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

        int[] cnt = new int[26];
        for (int i = 0; i < n; i++) cnt[s.charAt(i) - 'A']++;

        int odd = 0, oddIdx = -1;
        for (int c = 0; c < 26; c++) {
            if ((cnt[c] & 1) == 1) { odd++; oddIdx = c; }
        }
        if (odd > 1) {              // two lone letters cannot fit
            System.out.println("NO SOLUTION");
            return;
        }

        char[] out = new char[n];
        int left = 0, right = n - 1;
        for (int c = 0; c < 26; c++) {
            char ch = (char) ('A' + c);
            for (int k = 0; k < cnt[c] / 2; k++) {
                out[left++] = ch;
                out[right--] = ch;  // mirror image, same step
            }
        }
        if (odd == 1) out[left] = (char) ('A' + oddIdx);

        System.out.println(new String(out));
    }
}
```

One `readLine`, one `new String`, one `println` — three I/O
operations total, regardless of `n`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| All permutations | `O(n! · n)` | `O(n)` | Dead at n ≈ 11 |
| Sort + scan for partner | `O(n²)` | `O(n)` | ~2500 s, TLE |
| Count + mirrored fill | `O(n + 26)` | `O(n)` | ~10⁶ ops, passes |

## 7. Gotchas

- **The output text is `NO SOLUTION`** — uppercase, one space, no
  trailing punctuation. `No solution` or `IMPOSSIBLE` is a wrong
  answer on a problem you otherwise solved.
- **`odd ≥ 2` is the failure test, not `odd == 1`.** An odd-length
  string *must* have exactly one odd count; an even-length one must
  have zero. Testing `odd > 1` covers both cases without branching on
  the parity of `n`.
- **Never build the answer with `String +=` in a loop.** Java strings
  are immutable, so `10⁶` concatenations copy `~5·10¹¹` characters.
  Write into a `char[]` or a pre-sized `StringBuilder`.
- **`s.charAt(i) - 'A'` assumes clean input.** A stray `\r` from a
  Windows-style line ending indexes `cnt[-52]` and throws
  `ArrayIndexOutOfBoundsException`. `.trim()` before measuring `n`.
- **Do not `System.out.println` per character.** `10⁶` calls is a
  guaranteed TLE even though the algorithm is linear — trap #2 in
  `00-Java-Toolkit.md §4`.
- **`n = 1` is valid input** and always succeeds: one odd count, no
  pairs, the single letter lands in the centre.

## 8. Interview angle

- **What is probed:** do you reduce to the invariant immediately? The
  sentence "a palindrome is determined entirely by its character
  counts, and at most one may be odd" is the whole answer. Candidates
  who start writing a two-pointer rearrangement on the original string
  have not made the reduction.
- **The follow-up:** "count how many distinct palindromes are
  possible." That is a multinomial over the half-string:
  `(n/2)! / Π (cnt[c]/2)!`, times 1 (the centre is forced). It moves
  the problem from construction to counting, which is where the
  modular-arithmetic toolkit comes back.
- **The second follow-up:** "what if the alphabet is Unicode?" The
  `int[26]` becomes a `HashMap`, the complexity picks up a constant
  factor, and suddenly trap #6 in the toolkit matters — the right
  answer is to note the alphabet size explicitly rather than assume.
- **Transfers to:** LC 266 (Palindrome Permutation), LC 267
  (Palindrome Permutation II), LC 409 (Longest Palindrome) — all three
  are the same parity-of-counts argument with a different question
  attached.
