# Pokémon Scanner

An Android app for managing and tracking Pokémon card collections.
The app currently supports German and English.

## Features

- Scan Pokémon cards.
- Manage card collection and wishlists.
- Track card variants and quantities.
- View card details and estimated values.
- Organize cards by set.
- Share profiles and wishlists with friends (local only for now)
- Supported card languages (other languages are not guaranteed to work):
  - German
  - English
  - Japanese
  - Korean
  - Chinese (simplified & traditional)

## Usage

1. Open the app on your Android device.
2. Use the scanner to identify Pokémon cards.
3. Add scanned cards to your collection.
4. Manage quantities and card variants.
5. Browse your collection by set and view individual card details, including estimated values.

## Sources & Attribution

- **Card data, set information and card images:** [CardCorpus](https://www.cardcorpus.com/) ([API documentation](https://www.cardcorpus.com/docs))
- **Card price data:** [CardCorpus Prices](https://www.cardcorpus.com/docs/prices)
- **OCR / Text Recognition:** [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) and [Google ML Kit](https://developers.google.com/ml-kit/vision/text-recognition)

CardCorpus data is licensed under **CC BY 4.0**. Crediting CardCorpus because of using its data.