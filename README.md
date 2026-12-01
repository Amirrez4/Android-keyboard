# Gemini Voice Keyboard v2.0

نسخه‌ی دوم کیبورد هوشمند اندروید با قابلیت‌های جدید:
- **اصلاح کلید Enter**: در چت‌ها و فیلدهای چندخطی به جای ارسال پیام، خط جدید (`\n`) درج می‌کند.
- **کنترل دقیق نشانگر با کلید Space**: با کشیدن انگشت روی دکمه‌ی Space، نشانگر متن را جابه‌جا کنید و هم‌زمان پیش‌نمایش بزرگ‌نمایی‌شده‌ی متن اطراف مکان‌نما (`🔍 ...│...`) را روی نوار بالای کیبورد ببینید.
- **جسچر تایپینگ (Swipe Typing)**: پشتیبانی از کشیدن انگشت روی حروف فارسی و انگلیسی با نوار پیشنهاد ۳ کلمه‌ای و یادگیری خودکار کلمات پرکاربرد شما.
- **پنل ایموجی پیشرفته (مشابه تلگرام)**: دسته‌بندی کامل، جستجوی آنی فارسی و انگلیسی، تب پرکاربردها و انتخاب رنگ پوست با نگه‌داشتن انگشت روی ایموجی‌های دست و افراد.
- **کاراکترهای یونیکد و متنی بیشتر**: صفحه‌ی اختصاصی `♥★` شامل `♥ ♡ ❤ ❥ ★ ☆ ✦ → ← ✓ ✔ ✘ « » — … ± ≈ ∞ € ﷼`.
- **دکمه‌ی تغییر سریع مودهای هوش مصنوعی در نوار کیبورد**:
  - `⚡ زنده` (تایپ هم‌زمان با صحبت)
  - `🧠 هوشمند` (اصلاح نگارش و نیم‌فاصله)
  - `✨ پرامپت` (تبدیل ایده‌ی گفتاری به پرامپت مهندسی‌شده)
  - `📜 رسمی` (تبدیل محاوره به نامه رسمی اداری)
  - `🎉 صمیمی` (افزودن ایموجی و لحن شاد متناسب با معنا)
  - `🌐 ترجمه` (ترجمه هم‌زمان به انگلیسی)
  - `📋 خلاصه` (ساختاردهی به صورت بولت‌پوینت)
  - `✍️ دلخواه` (پرامپت اختصاصی کاربر)
- **استخراج متن از تصویر (📷 Gemini OCR)**: گرفتن عکس با دوربین یا انتخاب از گالری، انتخاب دقیق بخش دلخواه تصویر با کادر تعاملی و درج مستقیم متن فارسی/انگلیسی در فیلد فعال.


## بازطراحی رابط کاربری

در این نسخه، رابط تنظیمات و ابزار OCR با یک زبان بصری تازه بازطراحی شده‌اند:
- صفحه تنظیمات با هدر گرادیانی، کارت‌های تفکیک‌شده، تیترهای مرحله‌ای و فیلدهای Material طراحی شده است.
- بخش‌های مجوزها، کلید API، انتخاب مدل، مود صوتی، رفتار کیبورد و آدرس API از نظر بصری گروه‌بندی شده‌اند.
- ابزار OCR با پالت تیره هماهنگ با خود کیبورد، دکمه‌های برجسته‌تر و کادر ویرایش خواناتر به‌روزرسانی شده است.
- رنگ‌بندی کلیدها، نوار ابزار، کلیدهای ویژه و نشانگر مود به طیف سرمه‌ای/ایندیگو تغییر کرده است.
- آیکون برنامه نیز با نشان ستاره‌ای الهام‌گرفته از قابلیت‌های هوشمند بازطراحی شده است.

منطق اصلی کیبورد، درخواست‌های Gemini، تایپ صوتی، OCR، جسچرها و تنظیمات ذخیره‌شده دست‌نخورده نگه داشته شده‌اند.


## Emoji panel update

- Added dedicated categories for travel/places, sports/activities, symbols and flags.
- Added a global skin-tone selector (🎨) in the emoji panel; the selected tone is persisted and applied to supported people/hand emojis.
- Improved skin-tone insertion for ZWJ emoji sequences and variation selectors.
- Category tabs now scroll horizontally, so the expanded category list remains usable on narrow screens.

**Compatibility note:** this project inserts standard Unicode emoji text through Android's input connection. Telegram Premium custom emoji packs (animated TGS/WebM or static sticker documents) are a separate Telegram feature and cannot be reproduced as ordinary Unicode characters. Displaying/sending those packs requires Telegram sticker/custom-emoji integration and the relevant Telegram account/API permissions.
