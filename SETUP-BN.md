# FastCode — সেটআপ গাইড (বাংলা)

FastCode = AntiGem 2.0.8-এর আপডেট করা নিজস্ব সংস্করণ (GPLv3, সোর্স খোলা রাখতে হবে,
কৃতিত্ব NOTICE.md-তে আছে)। সব ফিচার আগের মতোই আছে; শুধু কুইজের ৭টা ইংরেজি প্রশ্ন
বাদ দেওয়া হয়েছে।

## ১) আলাদা GitHub অ্যাকাউন্টে APK বিল্ড

1. আলাদা GitHub অ্যাকাউন্টে নতুন রিপো বানান, নাম **FastCode** (Public রাখুন — GPLv3)।
2. এই ZIP-এর ভেতরের `fastcode/` ফোল্ডারের সব ফাইল রিপোতে আপলোড করুন
   (ফোনে একে একে আপলোড কঠিন হলে কম্পিউটার/কারো সাহায্য নিন, অথবা GitHub-এর
   "uploading an existing file" দিয়ে ZIP-এর ফাইলগুলো টেনে ছাড়ুন)।
3. আপলোড হলেই **Actions** ট্যাবে "FastCode Build (debug APK)" নিজে থেকে চলবে
   (না চললে Actions → FastCode Build → Run workflow)।
4. বিল্ড শেষ হলে ওই রানের নিচে **Artifacts → FastCode-debug-apk** থেকে APK নামান।
   এটা debug APK — ফোনে ইনস্টল করে টেস্ট করা যাবে।

## ২) Firebase (অ্যাডমিন নিয়ন্ত্রণ চালু করতে)

অ্যাডমিন প্যানেল ছাড়াও অ্যাপ পুরোপুরি চলবে। নিয়ন্ত্রণ চালু করতে:

1. https://console.firebase.google.com → **Add project** → নাম দিন `FastCode`
   (Fast AI-এর প্রজেক্ট থেকে আলাদা, নতুন প্রজেক্ট)।
2. বামে **Build → Firestore Database → Create database** (Production mode)।
3. **Build → Authentication → Get started → Email/Password চালু করুন**, তারপর
   **Users → Add user** দিয়ে নিজের অ্যাডমিন ইমেইল + পাসওয়ার্ড বানান।
4. **Project settings (⚙) → General** থেকে **Project ID** আর **Web API Key** নোট করুন।
5. Firestore → **Rules** ট্যাবে নিচের নিয়ম বসিয়ে Publish করুন
   (`YOUR_ADMIN_EMAIL`-এর জায়গায় নিজের ইমেইল):

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /config/app {
      allow read: if true;
      allow write: if request.auth != null
                   && request.auth.token.email == "YOUR_ADMIN_EMAIL";
    }
    match /{document=**} {
      allow read, write: if false;
    }
  }
}
```

6. অ্যাপে তথ্য বসান: `app/src/main/assets/fastcode-remote.json` ফাইলে
   `firebaseProjectId` আর `firebaseApiKey` বসিয়ে আবার বিল্ড করুন।
   (google-services.json লাগবে না — অ্যাপ REST দিয়ে পড়ে।)
7. ওয়েব অ্যাডমিন প্যানেল: `admin-panel/index.html` ফাইলের ওপরে একই তথ্য +
   অ্যাডমিন ইমেইল বসান। ফাইলটা যেকোনো হোস্টিংয়ে (Netlify/GitHub Pages)
   তুললেই ফোনের ব্রাউজার থেকে নিয়ন্ত্রণ করা যাবে।
8. Android অ্যাডমিন অ্যাপ: `admin-app/` ফোল্ডারটা আলাদা প্রজেক্ট —
   `admin-app/app/src/main/java/ai/fastcode/admin/MainActivity.kt`-এর ওপরে
   একই তথ্য বসিয়ে ওই ফোল্ডার থেকে বিল্ড করুন (`./gradlew assembleDebug`)।

## ৩) অ্যাডমিন প্যানেল থেকে যা নিয়ন্ত্রণ করা যাবে

- **minVersionCode**: এর চেয়ে পুরনো সংস্করণ চলবে না — "আপডেট করুন" স্ক্রিন
  দেখাবে, ডাউনলোড বাটনে `downloadUrl` খুলবে। নতুন APK ছাড়লে এর মান বাড়ান
  (নতুন APK-র versionCode পর্যন্ত)। 0 = বন্ধ।
- **forceUpdate**: ফোর্স আপডেট চালু/বন্ধ (minVersionCode-এর সাথে কাজ করে)।
- **maintenanceMode**: চালু করলে সব ইউজারের অ্যাপে রক্ষণাবেক্ষণ স্ক্রিন।
- **announcement**: অ্যাপের ওপরে ঘোষণা ব্যানার (খালি রাখলে নেই)।
- **message**: আপডেট/রক্ষণাবেক্ষণ স্ক্রিনের লেখা।
- **featureFlags**: ভবিষ্যতের ফিচার চালু/বন্ধের জন্য (নাম=true/false)।

ইউজার লগইন বাধ্যতামূলক করা হয়নি — আগের মতো লগইন ছাড়াই অ্যাপ চলবে,
কেউ আটকে যাবে না।

## ৪) জানা সীমাবদ্ধতা (সৎভাবে)

- এই ZIP Muse-এর মেশিনে কম্পাইল করে যাচাই করা হয়নি (Gradle বিল্ড এখানে
  চলে না); প্রথম বিল্ড আপনার আলাদা GitHub অ্যাকাউন্টের Actions-এ হবে।
- Linux পরিবেশ (~৩৮১ MB) এখনো মূল AntiGem-এর রিলিজ থেকে ডাউনলোড হয়।
  পরে নিজের রিপোতে একই ফাইল তুলে লিংক বদলানো যাবে (PLAN.md-তে লেখা আছে)।
- Release (সাইন করা) APK-র জন্য নিজের keystore লাগবে; debug APK টেস্টের জন্য যথেষ্ট।
