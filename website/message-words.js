// What a message can look like, and messages that are ready to send in every language of the app. An admin can change every word first.
export const LOOKS = [["plain", "Plain"], ["newyear", "New Year"], ["release", "Big release"], ["party", "Celebration"], ["thanks", "Thank you"], ["notice", "Important"]];

const make = (name, look, words) => ({ name, look, words: Object.fromEntries(Object.entries(words).map(([lang, [title, ...lines]]) => [lang, { title, text: lines.join("\n\n") }])) });

export const READY = [
  make("New Year greeting", "newyear", {
    en: ["Happy New Year!", "A whole year of new chapters is ahead. I hope yours is full of good stories.", "Thank you for reading with Runiyomi.", "Rubiks"],
    de: ["Frohes neues Jahr!", "Vor uns liegt ein ganzes Jahr voller neuer Kapitel. Ich wünsche dir viele gute Geschichten.", "Danke, dass du mit Runiyomi liest.", "Rubiks"],
    es: ["¡Feliz Año Nuevo!", "Nos espera un año entero de capítulos nuevos. Espero que el tuyo esté lleno de buenas historias.", "Gracias por leer con Runiyomi.", "Rubiks"],
    fr: ["Bonne année !", "Une année entière de nouveaux chapitres nous attend. Je vous la souhaite pleine de belles histoires.", "Merci de lire avec Runiyomi.", "Rubiks"],
    pt: ["Feliz Ano Novo!", "Temos um ano inteiro de capítulos novos pela frente. Espero que o seu seja cheio de boas histórias.", "Valeu por ler com o Runiyomi.", "Rubiks"],
    id: ["Selamat Tahun Baru!", "Setahun penuh bab baru sudah menanti. Semoga tahunmu penuh cerita yang bagus.", "Terima kasih sudah membaca dengan Runiyomi.", "Rubiks"],
    ru: ["С Новым годом!", "Впереди целый год новых глав. Желаю вам много хороших историй.", "Спасибо, что читаете с Runiyomi.", "Rubiks"],
    ar: ["سنة جديدة سعيدة!", "أمامنا سنة كاملة من الفصول الجديدة. أتمنى أن تكون سنتك مليئة بالقصص الجميلة.", "شكرًا لأنك تقرأ مع Runiyomi.", "Rubiks"],
    ja: ["あけましておめでとうございます！", "新しい章でいっぱいの一年が始まります。素敵な物語にたくさん出会えますように。", "Runiyomiで読んでくれてありがとうございます。", "Rubiks"],
    ko: ["새해 복 많이 받으세요!", "새로운 화로 가득한 한 해가 시작됩니다. 좋은 이야기를 많이 만나시길 바랍니다.", "Runiyomi와 함께 읽어 주셔서 감사합니다.", "Rubiks"],
    zh: ["新年快乐！", "新的一年，有一整年的新章节等着你。希望你遇到很多好故事。", "谢谢你用 Runiyomi 看漫画。", "Rubiks"],
  }),
  make("1.0.0 is here", "release", {
    en: ["Runiyomi 1.0.0 is here", "This is the first full version. You can read a manga in your own language, publish one yourself, and choose how the app looks.", "Get it under More → About.", "Rubiks"],
    de: ["Runiyomi 1.0.0 ist da", "Das ist die erste richtige Version. Du kannst einen Manga in deiner Sprache lesen, selbst einen veröffentlichen und dir aussuchen, wie die App aussieht.", "Du bekommst sie unter Mehr → Über.", "Rubiks"],
    es: ["Runiyomi 1.0.0 ya está aquí", "Es la primera versión completa. Puedes leer un manga en tu idioma, publicar uno tuyo y elegir cómo se ve la app.", "La tienes en Más → Acerca de.", "Rubiks"],
    fr: ["Runiyomi 1.0.0 est là", "C’est la première version complète. Vous pouvez lire un manga dans votre langue, en publier un vous-même et choisir l’apparence de l’application.", "Elle est dans Plus → À propos.", "Rubiks"],
    pt: ["O Runiyomi 1.0.0 chegou", "Esta é a primeira versão completa. Você pode ler um mangá no seu idioma, publicar o seu e escolher a aparência do app.", "Ela está em Mais → Sobre.", "Rubiks"],
    id: ["Runiyomi 1.0.0 sudah hadir", "Ini versi lengkap yang pertama. Kamu bisa membaca manga dalam bahasamu, menerbitkan mangamu sendiri, dan memilih tampilan aplikasi.", "Dapatkan di Lainnya → Tentang.", "Rubiks"],
    ru: ["Вышла Runiyomi 1.0.0", "Это первая полная версия. Можно читать мангу на своём языке, публиковать свою и выбирать, как выглядит приложение.", "Она в разделе «Больше» → «Информация».", "Rubiks"],
    ar: ["وصل Runiyomi 1.0.0", "هذا أول إصدار كامل. يمكنك قراءة المانجا بلغتك، ونشر مانجا من صنعك، واختيار شكل التطبيق.", "تجده في المزيد ← حول التطبيق.", "Rubiks"],
    ja: ["Runiyomi 1.0.0が登場", "初めての正式版です。漫画を自分の言語で読んだり、自分の漫画を公開したり、アプリの見た目を選んだりできます。", "「その他」→「アプリについて」から入手できます。", "Rubiks"],
    ko: ["Runiyomi 1.0.0이 나왔습니다", "첫 번째 정식 버전입니다. 만화를 내 언어로 읽고, 직접 만화를 공개하고, 앱의 모습을 고를 수 있습니다.", "더 보기 → 정보에서 받으세요.", "Rubiks"],
    zh: ["Runiyomi 1.0.0 来了", "这是第一个正式版本。你可以用自己的语言看漫画，发布自己的漫画，还可以选择应用的外观。", "在“更多”→“关于”里更新。", "Rubiks"],
  }),
  make("Thank you", "thanks", {
    en: ["Thank you", "I make Runiyomi on my own, so every idea and every problem you report really helps me. Keep them coming.", "Rubiks"],
    de: ["Danke", "Ich mache Runiyomi allein. Jede Idee und jedes Problem, das du mir meldest, hilft mir wirklich. Mach weiter so.", "Rubiks"],
    es: ["Gracias", "Hago Runiyomi por mi cuenta, así que cada idea y cada problema que me cuentas me ayuda mucho. Sigue así.", "Rubiks"],
    fr: ["Merci", "Je fais Runiyomi par mes propres moyens. Chaque idée et chaque problème que vous me signalez m’aide vraiment. Continuez !", "Rubiks"],
    pt: ["Valeu!", "Eu faço o Runiyomi por conta própria, então cada ideia e cada problema que você me conta ajuda muito. Continue assim.", "Rubiks"],
    id: ["Terima kasih", "Saya membuat Runiyomi sendirian, jadi setiap ide dan masalah yang kamu laporkan sangat membantu. Terus kirimkan ya.", "Rubiks"],
    ru: ["Спасибо", "Я делаю Runiyomi в одиночку, поэтому каждая ваша идея и каждое сообщение об ошибке очень помогают. Пишите ещё.", "Rubiks"],
    ar: ["شكرًا لك", "أعمل على Runiyomi وحدي، لذلك كل فكرة وكل مشكلة تخبرني بها تساعدني فعلًا. لا تتوقف عن إرسالها.", "Rubiks"],
    ja: ["ありがとうございます", "Runiyomiは一人で作っています。いただくアイデアや不具合の報告は、どれも本当に助かっています。これからもぜひ送ってください。", "Rubiks"],
    ko: ["감사합니다", "Runiyomi는 혼자 만들고 있습니다. 보내 주시는 아이디어와 문제 신고 하나하나가 정말 큰 도움이 됩니다. 앞으로도 많이 보내 주세요.", "Rubiks"],
    zh: ["谢谢你", "Runiyomi 是我一个人做的，你的每个想法和每次反馈都真的很有帮助。请继续告诉我。", "Rubiks"],
  }),
];
