# CallSync (Android)

CallSync হলো Jetpack Compose ও Firebase-ভিত্তিক একটি কল রেকর্ডিং ও ক্লাউড সিঙ্ক অ্যান্ড্রয়েড অ্যাপ।

## প্রধান ফিচারসমূহ
- ইনকামিং/আউটগোয়িং/ম্যানুয়াল কল রেকর্ডিং ও অটো-সোর্স ফলব্যাক (AudioRecord + MediaRecorder)
- কম এমবি ব্যবহারে স্পষ্ট ভয়েস রেকর্ডিং (`24 kbps` / `32 kbps` AAC-LC, সব নেটওয়ার্কে সিঙ্ক)
- অফলাইন ভল্ট কিউ ও স্বয়ংক্রিয় ক্লাউড রিট্রাই (`CallMonitorService` + `PendingCloudUploadManager`)
- কল রেকর্ডিং লাইব্রেরি, সার্চ, ফিল্টার, ইনলাইন প্লেয়ার (+Voice Boost), ও এক্সপোর্ট (CSV / Excel / JSON)
- PIN ও বায়োমেট্রিক **App Lock** সুরক্ষা

---

## GitHub থেকে APK রিলিজ করার নিয়ম

এই রিপোজিটরিতে `.github/workflows/release-apk.yml` যুক্ত করা আছে, যা স্বয়ংক্রিয়ভাবে APK বিল্ড ও **GitHub Release** প্রকাশ করে।

### পদ্ধতি ১: কোড পুশ করলেই অটো APK (সবচেয়ে সহজ)
`main` বা `master` ব্রাঞ্চে কোড পুশ/সিঙ্ক করলেই কয়েক মিনিটের মধ্যে GitHub-এর **Releases** ট্যাবে **`latest`** নামে ডাউনলোডযোগ্য `.apk` ও `.sha256` ফাইল তৈরি/আপডেট হয়ে যাবে।

### পদ্ধতি ২: ভার্সন ট্যাগ পুশ করে স্থায়ী রিলিজ
```bash
git tag v1.0.0
git push origin v1.0.0
```
কয়েক মিনিটের মধ্যে GitHub-এর **Releases** ট্যাবে `CallSync-v1.0.0-*.apk` এবং `.sha256` ফাইল ডাউনলোডের জন্য তৈরি হয়ে যাবে।

### পদ্ধতি ৩: GitHub Actions থেকে ম্যানুয়ালি
1. GitHub রিপোজিটরির **Actions** ট্যাবে যান।
2. **Build & Release CallSync APK** সিলেক্ট করুন।
3. **Run workflow** ক্লিক করুন (খালি রাখলে `latest` রিলিজ আপডেট হবে, অথবা `release_tag` যেমন `v1.0.0` দিতে পারেন)।

---

## Signed Release APK সেটআপ (ঐচ্ছিক কিন্তু সুপারিশকৃত)

কোনো Secret না দিলেও Workflow স্বয়ংক্রিয়ভাবে একটি installable **debug APK** রিলিজ করবে। তবে স্থায়ী Play/Production-স্টাইল **signed release APK** চাইলে GitHub-এর **Settings → Secrets and variables → Actions**-এ নিচের Secret গুলো যোগ করুন:

1. নিজের release keystore তৈরি করুন (একবার):
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Base64 এনকোড করুন:
   ```bash
   base64 -w 0 my-upload-key.jks
   ```
3. GitHub Secrets-এ যোগ করুন:
   - `KEYSTORE_BASE64`: উপরের Base64 স্ট্রিং
   - `STORE_PASSWORD`: keystore পাসওয়ার্ড
   - `KEY_PASSWORD`: key পাসওয়ার্ড
   - `GOOGLE_SERVICES_JSON` *(ঐচ্ছিক, যদি `app/google-services.json` রিপোতে না রাখেন)*

> **নোট (Google Sign-In):** Release APK দিয়ে Google Sign-In চালাতে release keystore-এর **SHA-1** ফিঙ্গারপ্রিন্ট Firebase Console → Project Settings → Android App-এ যোগ করে নিন:
> ```bash
> keytool -list -v -keystore my-upload-key.jks -alias upload
> ```

**নিরাপত্তা:** কখনোই `my-upload-key.jks` বা পাসওয়ার্ড GitHub রিপোজিটরিতে সরাসরি আপলোড করবেন না (`.gitignore`-এ এটি ব্লক করা আছে)।
