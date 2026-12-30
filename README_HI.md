# True Safety — Android + Supabase Complete Code Bundle

## इस ज़िप में क्या-क्या शामिल है?
1. `app/src/main/assets/true_safety_demo.html` — AMOLED डार्क Truecaller जैसा पूरा ऐप (Dialer, Caller ID पॉपअप, Ad स्लॉट, AI स्कैनर, Family Alert, Supabase JS जुड़ा हुआ — बिना डेमो नंबर व बिना Pro टैब)।
2. `app/src/main/AndroidManifest.xml` — सभी अनुमतियाँ और दोनों कॉल हुक्स (`PhoneStateReceiver` + `OverlayService` + `TrueSafetyCallScreeningService`)।
3. `app/src/main/java/com/truesafety/app/SupabaseConfig.kt` — अपनी Supabase URL और Anon Key यहाँ एक जगह डालें।
4. `app/src/main/java/com/truesafety/app/MainActivity.kt` — WebView + Runtime Permissions + `Display over other apps` अनुमति।
5. `app/src/main/java/com/truesafety/app/PhoneStateReceiver.kt` — **बिना Default Caller ID & Spam सेटिंग बदले** इनकमिंग कॉल पकड़ने वाला रिसीवर।
6. `app/src/main/java/com/truesafety/app/OverlayService.kt` — कॉल स्क्रीन के ऊपर फ्लोटिंग Caller ID पॉपअप + नीचे Ad Banner स्लॉट + लाइव Supabase लुकअप।
7. `supabase_setup.sql` — पूरा Supabase SQL (टेबल्स + RPC फंक्शन + RLS + Grant)।

## चलाने के 3 आसान स्टेप
1. Supabase **SQL Editor** में सिर्फ `supabase_setup.sql` पेस्ट करके Run करें।
2. `SupabaseConfig.kt` में `YOUR_SUPABASE_URL` और `YOUR_SUPABASE_ANON_KEY` डालें।
3. इन फाइलों को अपने Android Studio प्रोजेक्ट में कॉपी करें, APK बनाएँ और फोन में **Display over other apps** व **Phone** अनुमतियाँ दें।
