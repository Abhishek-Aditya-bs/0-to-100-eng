/*
Problem 30: Encode and Decode TinyURL  [Arrays & Hashing | Medium]
LeetCode: 535 - https://leetcode.com/problems/encode-and-decode-tinyurl/

--- PROBLEM STATEMENT ---
TinyURL is a URL shortening service where you enter a long URL such as
https://leetcode.com/problems/design-tinyurl and it returns a short URL such as
http://tinyurl.com/4e9iAk. Design a class with `encode(String longUrl)` that
compresses a URL to a short URL and `decode(String shortUrl)` that restores the
original. There is no restriction on how your encode/decode algorithm should work;
you only need to ensure that decode(encode(url)) == url for any valid URL.

Constraints:
- 1 <= url.length <= 10^4
- url is guaranteed to be a valid URL
- decode must return the exact original URL passed to encode

Example:
  url = "https://leetcode.com/problems/design-tinyurl"
  encode(url) -> "http://tinyurl.com/0"   (an example short form)
  decode("http://tinyurl.com/0") -> "https://leetcode.com/problems/design-tinyurl"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to "encode" by hashing the long URL (e.g., hashCode or a base
conversion of the string) and hope it is unique. The risk is hash collisions: two
different long URLs could map to the same short key and corrupt the round-trip.
Guarding against collisions then requires storing a mapping anyway, so the pure
hash approach buys nothing reliable.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a hash map from short code -> long URL. On encode, generate a unique key
(simplest: an incrementing counter, or a random/base62 token) that has not been
used, store longUrl under it, and return the host prefix plus that key. On decode,
strip the prefix to recover the key and return the stored long URL. This guarantees
correct round-trips and O(1) average encode/decode. A counter gives deterministic
uniqueness; base62 random tokens look more "TinyURL-like" but need a collision
check loop.
*/

import java.util.*;

class EncodeAndDecodeTinyURL {

    static class Codec {
        private final Map<String, String> keyToUrl = new HashMap<>();
        private int counter = 0;
        private static final String PREFIX = "http://tinyurl.com/";

        // Encodes a URL to a shortened URL using a monotonically increasing key.
        public String encode(String longUrl) {
            String key = Integer.toString(counter++); // unique key per call
            keyToUrl.put(key, longUrl);                // remember the mapping
            return PREFIX + key;
        }

        // Decodes a shortened URL back to its original URL.
        public String decode(String shortUrl) {
            String key = shortUrl.substring(PREFIX.length()); // strip the host prefix
            return keyToUrl.get(key);                          // look up the original
        }
    }

    public static void main(String[] args) {
        Codec codec = new Codec();
        String url = "https://leetcode.com/problems/design-tinyurl";
        String tiny = codec.encode(url);
        System.out.println("Short:   " + tiny);            // http://tinyurl.com/0
        System.out.println("Decoded: " + codec.decode(tiny)); // original URL
        System.out.println("Round-trip ok: " + url.equals(codec.decode(tiny))); // true
    }
}

/* COMPLEXITY: Time O(1) average per encode/decode, Space O(n) for n stored URLs.
   TIPS/GOTCHAS: Store a map for guaranteed round-trips; don't rely on raw hashing (collisions). Counter keys are simplest and unique. */
