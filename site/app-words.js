// Copies the ready-made questions and messages of the admin page into the app: `node site/app-words.js`. Tests say when it's needed.
import { writeFileSync } from "node:fs";
import { LOOKS, READY } from "../website/message-words.js";
import { READY as QUESTIONS } from "../website/survey-words.js";

const put = (name, what) => writeFileSync(new URL(`../android/app/src/main/assets/desk/${name}.json`, import.meta.url), JSON.stringify(what));
put("surveys", QUESTIONS);
put("messages", { looks: LOOKS.map(([id, name]) => ({ id, name })), ready: READY });
