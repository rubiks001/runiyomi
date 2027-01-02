// What a series can be: its genres, in every language of the app, and the languages it can be written in.
import { LANGUAGES } from "./worker.js";

const ORDER = ["en", "es", "pt", "fr", "de", "id", "ru", "ar", "ja", "ko", "zh"];
const NAMES = {
  action: "Action|Acción|Ação|Action|Action|Aksi|Боевик|أكشن|アクション|액션|动作",
  adventure: "Adventure|Aventura|Aventura|Aventure|Abenteuer|Petualangan|Приключения|مغامرات|冒険|모험|冒险",
  comedy: "Comedy|Comedia|Comédia|Comédie|Komödie|Komedi|Комедия|كوميديا|コメディ|코미디|喜剧",
  crime: "Crime|Crimen|Crime|Policier|Krimi|Kriminal|Криминал|جريمة|犯罪|범죄|犯罪",
  drama: "Drama|Drama|Drama|Drame|Drama|Drama|Драма|دراما|ドラマ|드라마|剧情",
  fantasy: "Fantasy|Fantasía|Fantasia|Fantasy|Fantasy|Fantasi|Фэнтези|فانتازيا|ファンタジー|판타지|奇幻",
  historical: "Historical|Histórico|Histórico|Historique|Historisch|Sejarah|Исторический|تاريخي|歴史|역사|历史",
  horror: "Horror|Terror|Terror|Horreur|Horror|Horor|Ужасы|رعب|ホラー|공포|恐怖",
  magic: "Magic|Magia|Magia|Magie|Magie|Sihir|Магия|سحر|魔法|마법|魔法",
  martial: "Martial arts|Artes marciales|Artes marciais|Arts martiaux|Kampfkunst|Bela diri|Боевые искусства|فنون قتالية|格闘|무술|武术",
  music: "Music|Música|Música|Musique|Musik|Musik|Музыка|موسيقى|音楽|음악|音乐",
  mystery: "Mystery|Misterio|Mistério|Mystère|Mystery|Misteri|Детектив|غموض|ミステリー|미스터리|悬疑",
  romance: "Romance|Romance|Romance|Romance|Romantik|Romantis|Романтика|رومانسي|恋愛|로맨스|恋爱",
  school: "School life|Vida escolar|Vida escolar|Vie scolaire|Schulleben|Kehidupan sekolah|Школа|حياة مدرسية|学園|학원|校园",
  scifi: "Science fiction|Ciencia ficción|Ficção científica|Science-fiction|Science-Fiction|Fiksi ilmiah|Фантастика|خيال علمي|SF|SF|科幻",
  slice: "Everyday life|Vida cotidiana|Cotidiano|Tranche de vie|Alltag|Kehidupan sehari-hari|Повседневность|الحياة اليومية|日常|일상|日常",
  sports: "Sports|Deportes|Esportes|Sport|Sport|Olahraga|Спорт|رياضة|スポーツ|스포츠|体育",
  superhero: "Superheroes|Superhéroes|Super-heróis|Super-héros|Superhelden|Pahlawan super|Супергерои|أبطال خارقون|ヒーロー|슈퍼히어로|超级英雄",
  supernatural: "Supernatural|Sobrenatural|Sobrenatural|Surnaturel|Übernatürliches|Supernatural|Сверхъестественное|خوارق|超自然|초자연|超自然",
  thriller: "Thriller|Suspense|Suspense|Thriller|Thriller|Thriller|Триллер|إثارة|サスペンス|스릴러|惊悚",
};
/** Everything there are words for, and a few more that people draw in. */
export const LANGS = () => [...LANGUAGES, "bn", "fil", "ha", "hi", "ig", "it", "ms", "nl", "pcm", "pl", "sw", "th", "tr", "uk", "vi", "yo"];
export const isGenre = (id) => typeof id === "string" && Object.hasOwn(NAMES, id);
export const genreName = (id, lang) => NAMES[id].split("|")[Math.max(0, ORDER.indexOf(lang))];
export const genres = (lang) => Object.keys(NAMES).map((id) => ({ id, name: genreName(id, lang) }));
