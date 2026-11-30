# نور ستوديو · Noor Studio

تطبيق Android مجاني لتوليد الصور بالذكاء الاصطناعي وتعديلها بأوامر نصية.
Application Android gratuite pour créer et modifier des images par instructions.

**تنزيل APK · Télécharger :** https://github.com/amineamjf/settings.gradle/releases/download/latest/NoorStudio-debug.apk

## التشغيل لأول مرة
1. نزّل الملف على الهاتف وافتحه، واسمح بالتثبيت من هذا المصدر.
2. اضغط «إنشاء صورة»، أو «اختيار صورة وتعديلها».
3. اكتب الأمر (الإنجليزية تعطي أفضل النتائج) ثم وافق على إشعار إرسال الصور.
4. لحصة أكبر (اختياري): من الإعدادات أضف رمز Hugging Face مجانياً من نوع Read.

## المحركات وحدودها (تم التحقق يوم 30/11/2026)
| المحرك | الوظيفة | الحدود |
|---|---|---|
| Hugging Face ZeroGPU: FLUX.2 Klein 4B | توليد + تعديل + مراجع | دون حساب: دقيقتا GPU يومياً أو عدد تشغيلات محدود جداً حسب IP. حساب مجاني: 5 دقائق |
| Cloudflare Workers AI (اختياري، حسابك) | توليد + تعديل + مراجع | 10000 neuron يومياً؛ المدخلات أقل من 512px. استعمل خطة Free فقط |
| AI Horde | توليد، وإعادة رسم (ليست تعديلاً) | مجاني، أولوية دنيا دون حساب، صور صغيرة |

مصادر: [ZeroGPU](https://huggingface.co/docs/hub/en/spaces-zerogpu) ·
[Cloudflare pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/) ·
[AI Horde](https://github.com/Haidra-Org/AI-Horde)

واجهات Hugging Face عروض عامة يديرها أصحابها وقد تتوقف أو تتغير دون إشعار.

> **ملاحظة:** دون رمز Hugging Face لا تتوفر إلا تشغيلات قليلة جداً (حوالي 2 إلى 3 في الاختبارات). أضف رمزاً مجانياً من نوع Read في الإعدادات.

## حالة الاختبار (30/11/2026)
- نجح فعلاً: التوليد، والتعديل بالأوامر، والتعديل بصورة مرجعية عبر FLUX دون حساب، والتوليد وإعادة الرسم عبر AI Horde.
- لم يُختبر مع الخدمة الحقيقية: Cloudflare ورمز Hugging Face (يتطلبان حساباً).
- حُذف محرك Qwen Image Edit لأنه أعاد خطأ من خادم الخدمة في كل المحاولات.

## ما لا يتوفر
- جودة وثبات ملامح مطابقان لـ Nano Banana غير مضمونين.
- لا يوجد تحديد منطقة بالفرشاة (inpainting بقناع).
- لا توليد محلي على الهاتف.
- يتوقف الانتظار إذا أغلق النظام التطبيق؛ أبقه مفتوحاً.

## لماذا ليس مبنياً على SDAI-KMP؟
فُحص [SDAI-KMP](https://github.com/ShiftHackZ/SDAI-KMP) (AGPL-3.0). لا يضم مزوداً مجانياً للتعديل الحقيقي بالأوامر،
وواجهته مصممة لإعدادات Stable Diffusion، ويتكون من عشرات الوحدات مع مكتبات C++ أصلية، ولا يدعم العربية أو الفرنسية.
لذلك هذا تطبيق صغير مستقل لم يُنسخ إليه كوده.

## البناء
GitHub Actions: اختبارات، lint، APK، اختبار المحركات الحقيقية، واختبار على محاكي.
النتائج في الفروع `ci-report-build` و`ci-report-live-*` و`ci-report-emulator`.
