# Study JSON

Import one UTF-8 JSON object, up to 1 MiB. Set `version` to the integer `1`. Include one or more of `flashcards`, `quiz`, and `mindMap`. Unknown fields and incorrect types cause the import to fail before any data is written.

```json
{
  "version": 1,
  "flashcards": [
    {"front": "What is a vector?", "back": "A quantity with magnitude and direction.", "deck": "Physics"}
  ],
  "quiz": [
    {"prompt": "Which symbol represents velocity?", "choices": ["v", "m"], "answer": "v"},
    {"prompt": "What is the SI unit of speed?", "answer": "m/s"}
  ],
  "mindMap": {
    "label": "Motion",
    "children": [{"label": "Velocity"}, {"label": "Acceleration"}]
  }
}
```

Flashcards require `front` and `back` and accept an optional deck name of up to 120 characters. Each side may contain up to 4,000 characters.

Quiz questions require a prompt of up to 4,000 characters and an answer of up to 1,000. For multiple choice, include 2–6 distinct choices and write the correct choice verbatim as the answer. Omit choices or provide an empty array for short answer.

Mind map nodes require a label of up to 250 characters. A node may have an array of children. A map can contain up to 500 nodes and 20 levels. Flashcard and quiz arrays each accept up to 500 entries.

## Notebook backup

A `.localnote` file is ZIP version 1. The `notebook.json` manifest contains the data rows for one notebook, its pages, ink metadata, objects, bookmarks, audio clips, and study content. Files under `assets/` include binary stroke samples, attached media, original PDF bytes, and flashcard crops. The manifest replaces file locations with asset indexes. Restore assigns new IDs and copies all referenced files into app-private storage.

The archive reader accepts at most 15,000 entries and 512 MiB uncompressed, including 32 MiB for the manifest. Duplicate entries, invalid paths, and missing assets fail before the restored notebook is committed.
