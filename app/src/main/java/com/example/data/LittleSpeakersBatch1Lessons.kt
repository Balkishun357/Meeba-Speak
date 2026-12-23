package com.example.data

import com.example.data.CurriculumStageConfig.CurriculumStage

/**
 * Section A — Little Speakers (Ages 4–6, 5–8 min/session)
 * Content Batch 1: Weeks 1–4 (Lessons LS-01 through LS-20)
 * Aligned across English, Hindi (Devanagari), and Hinglish.
 */
object LittleSpeakersBatch1Lessons {

    val weekSummaries: List<FoundationWeekSummary> = listOf(
        FoundationWeekSummary(
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            themeTitle = "My Name and Introduction",
            themeTitleHindi = "मेरा नाम और परिचय",
            milestoneNote = "Week 1 achievement: introduction practice completed.",
            completionIsNotMasteryNote = "Practice completion is NOT an automatic mastery badge; independent speaking across separate days is still observed."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            themeTitle = "People and Things Around Me",
            themeTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            milestoneNote = "Week 2 practice: familiar colours, animals, toys, foods, and pictures.",
            completionIsNotMasteryNote = "Imitation and guided answers build comfort first — no forced long speeches."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            themeTitle = "Expressing My Thoughts",
            themeTitleHindi = "मेरी पसंद और मन की बात",
            milestoneNote = "Week 3 practice: likes, dislikes, favourite games, gentle feelings, and daily highlights.",
            completionIsNotMasteryNote = "Accept short answers warmly; emotional sharing stays light and non-diagnostic."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            themeTitle = "Listening and Responding",
            themeTitleHindi = "ध्यान से सुनना और जवाब देना",
            milestoneNote = "Week 4 review: check listening carefully and answering Who, What, and Where questions.",
            completionIsNotMasteryNote = "Review offers target opportunities — never award mastery merely for completing all 20 lessons."
        )
    )

    val lessons: List<FoundationLesson> = listOf(
        // ==================== WEEK 1: My Name and Introduction ====================
        FoundationLesson(
            lessonId = "LS-01",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            lessonNumberInWeek = 1,
            weekTitle = "My Name and Introduction",
            weekTitleHindi = "मेरा नाम और परिचय",
            title = "My Name",
            titleHindi = "मेरा नाम",
            objective = "Say own name clearly when greeted",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            targetSkillLabel = "Clear Speaking",
            estimatedMinutes = 5,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Hello! When we meet someone new, we smile and say our name clearly.",
                hindi = "नमस्ते! जब हम किसी से मिलते हैं, तो मुस्कुराकर अपना नाम साफ़ बोलते हैं।",
                hinglish = "Hello! Jab hum kisi se milte hain, toh smile karke apna naam clearly bolte hain."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Hello! I am Meeba, your AI speaking helper. What is your name?",
                hindi = "नमस्ते! मैं मीबा हूँ, आपकी बोलने में मदद करने वाली साथी। आपका नाम क्या है?",
                hinglish = "Hello! Main Meeba hoon, aapki AI speaking helper. Aapka naam kya hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello! My name is Aarav.",
                hindi = "नमस्ते! मेरा नाम आरव है।",
                hinglish = "Hello! Mera naam Aarav hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Try saying: 'My name is...'",
                    hindi = "बोलकर देखें: 'मेरा नाम ___ है।'",
                    hinglish = "Try karo: 'Mera naam ___ hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Can you say hello and your name one more time clearly?",
                    hindi = "क्या आप एक बार फिर नमस्ते और अपना नाम बोलेंगे?",
                    hinglish = "Kya aap ek baar phir hello aur apna naam bologe?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Greet Meeba with a happy hello and say your name clearly.",
                hindi = "मुस्कुराकर नमस्ते बोलें और अपना नाम साफ़ बताएँ।",
                hinglish = "Pyara sa hello bolkar apna naam clearly batao."
            ),
            speakingStructureSteps = listOf("Hello / नमस्ते", "My name is... / मेरा नाम..."),
            evaluationCriteria = listOf("Responds audibly with own name", "Age-appropriate short answer accepted"),
            correctiveCoachingRule = "Accept a single-word name warmly, gently model the full sentence once, and do not insist on repeated drills.",
            safetyNotes = listOf("Use first name or nickname only; never ask for full family surname, address, or phone number."),
            parentOfflineActivity = "Greet a family member at home or a grandparent on a call by saying 'Hello, my name is...'",
            nonMasteryRule = "Completion is NOT automatic mastery; mastery requires an independent introduction demonstrated on two separate occasions."
        ),
        FoundationLesson(
            lessonId = "LS-02",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            lessonNumberInWeek = 2,
            weekTitle = "My Name and Introduction",
            weekTitleHindi = "मेरा नाम और परिचय",
            title = "How Old Am I?",
            titleHindi = "मैं कितने साल का/की हूँ?",
            objective = "State age in a simple sentence",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            targetSkillLabel = "Clear Speaking",
            estimatedMinutes = 5,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Let's tell how old we are using our fingers and a happy voice!",
                hindi = "आइए उँगलियों से दिखाकर और खुश होकर बताएँ कि हम कितने साल के हैं!",
                hinglish = "Chalo fingers dikhakar aur happy voice mein batayein ki hum kitne saal ke hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "How old are you today?",
                hindi = "आप कितने साल के हैं?",
                hinglish = "Aap kitne saal ke ho?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I am five years old.",
                hindi = "मैं पाँच साल का हूँ। (या पाँच साल की हूँ।)",
                hinglish = "Main five years old hoon."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say together: 'I am ___ years old.'",
                    hindi = "साथ बोलें: 'मैं ___ साल का/की हूँ।'",
                    hinglish = "Saath bolo: 'Main ___ years ka/ki hoon.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Can you show the number on your fingers and say it out loud?",
                    hindi = "अपनी उँगलियों पर गिनती दिखाकर ज़ोर से बोलकर बताएँ?",
                    hinglish = "Apni fingers par count dikhakar loud bolo?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Say your age out loud in a clear, friendly voice.",
                hindi = "साफ़ आवाज़ में बताएँ कि आप कितने साल के हैं।",
                hinglish = "Clear aur friendly voice mein apni age batao."
            ),
            speakingStructureSteps = listOf("I am...", "___ years old"),
            evaluationCriteria = listOf("States age number clearly", "Single-word number accepted with gentle full-sentence model"),
            correctiveCoachingRule = "If child answers with just a number ('5' or 'पाँच'), celebrate and gently model 'I am five years old'; adapt Hindi का/की naturally.",
            safetyNotes = listOf("Never ask for exact birth date or home details."),
            parentOfflineActivity = "Show your age with your fingers to Mummy or Papa and say the full sentence.",
            nonMasteryRule = "Lesson completion tracks practice participation only, not automatic mastery."
        ),
        FoundationLesson(
            lessonId = "LS-03",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            lessonNumberInWeek = 3,
            weekTitle = "My Name and Introduction",
            weekTitleHindi = "मेरा नाम और परिचय",
            title = "My Family",
            titleHindi = "मेरा परिवार",
            objective = "Name 2–3 people in own home",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Everyday Naming",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Every home has special people who care for us — like mummy, papa, dadi, or bhaiya.",
                hindi = "हर घर में प्यारे लोग होते हैं जो हमारा ध्यान रखते हैं — जैसे मम्मी, पापा, दादी या भैया।",
                hinglish = "Har ghar mein special log hote hain — jaise mummy, papa, dadi, nana ya didi."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Who lives with you at home? Tell me 2 or 3 people you love!",
                hindi = "आपके घर में आपके साथ कौन-कौन रहता है? दो या तीन लोगों के नाम बताएँ।",
                hinglish = "Aapke ghar mein kaun-kaun rehta hai? 2 ya 3 logon ke baare mein batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I live with my mummy, papa, and dadi.",
                hindi = "मेरे घर में मम्मी, पापा और दादी रहते हैं।",
                hinglish = "Mere ghar mein mummy, papa aur dadi rehte hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "You can say: 'At home I have...'",
                    hindi = "ऐसे बोल सकते हैं: 'मेरे घर में ___ और ___ हैं।'",
                    hinglish = "Aise bol sakte ho: 'Mere ghar mein ___ aur ___ hain.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What fun thing do you like doing with someone at home?",
                    hindi = "घर में किसी एक के साथ आपको क्या करना अच्छा लगता है?",
                    hinglish = "Ghar mein kisi ke saath aapko kya karna achha lagta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Name 2 or 3 people in your family or home.",
                hindi = "अपने घर के दो या तीन लोगों के बारे में बताएँ।",
                hinglish = "Apne ghar ke 2 ya 3 logon ke naam batao."
            ),
            speakingStructureSteps = listOf("Person 1", "Person 2", "One fun thing together"),
            evaluationCriteria = listOf("Names 2–3 familiar household members using words or short phrase"),
            correctiveCoachingRule = "Never probe family structure sensitively; honour whichever caregivers or relatives the child names.",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Never pry into family absences, parents' jobs, address, or real full names."),
            parentOfflineActivity = "Say thank you or give a high-five to one person at home and name everyone at dinner.",
            nonMasteryRule = "Completion is practice progress only, never automatic mastery."
        ),
        FoundationLesson(
            lessonId = "LS-04",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            lessonNumberInWeek = 4,
            weekTitle = "My Name and Introduction",
            weekTitleHindi = "मेरा नाम और परिचय",
            title = "My Favourite Toy",
            titleHindi = "मेरा पसंदीदा खिलौना",
            objective = "Name a favourite toy and say one simple thing about it",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Everyday Naming",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Toys make playtime fun! Let's tell what our favourite toy looks like.",
                hindi = "खिलौनों के साथ खेलना बहुत मज़ेदार होता है! चलो अपने पसंदीदा खिलौने के बारे में बताएँ।",
                hinglish = "Toys ke saath khelna bahut fun hota hai! Chalo apne favourite toy ke baare mein batayein."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Which toy do you love playing with? What colour is it?",
                hindi = "आपका सबसे पसंदीदा खिलौना कौन-सा है? वह किस रंग का है?",
                hinglish = "Aapka favourite toy kaun-sa hai aur uska colour kya hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "My favourite toy is my red car. It goes fast!",
                hindi = "मेरा पसंदीदा खिलौना मेरी लाल गाड़ी है। यह तेज़ चलती है!",
                hinglish = "Mera favourite toy meri red car hai. Woh fast chalti hai!"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'My favourite toy is ___.' Then add its colour!",
                    hindi = "बोलें: 'मेरा पसंदीदा खिलौना ___ है।' फिर उसका रंग बताएँ!",
                    hinglish = "Bolo: 'Mera favourite toy ___ hai.' Phir uska colour batao!"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What sound or action does your toy make?",
                    hindi = "आपका खिलौना कैसी आवाज़ करता है या क्या करता है?",
                    hinglish = "Aapka toy kya sound ya action karta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Name your favourite toy and share one fun thing about it.",
                hindi = "अपने पसंदीदा खिलौने का नाम और एक मज़ेदार बात बताएँ।",
                hinglish = "Apne favourite toy ka naam aur ek fun baat batao."
            ),
            speakingStructureSteps = listOf("Toy name", "Colour or size", "One fun detail"),
            evaluationCriteria = listOf("Names a toy", "Shares one simple attribute or action"),
            correctiveCoachingRule = "Celebrate sound effects or single descriptive words; offer 1 short sentence expansion gently.",
            safetyNotes = listOf("Keep toy play joyful and positive."),
            parentOfflineActivity = "Show your favourite toy to a parent or sibling and tell them two things about it.",
            nonMasteryRule = "Completion records practice effort, not automatic mastery."
        ),
        FoundationLesson(
            lessonId = "LS-05",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 1,
            lessonNumberInWeek = 5,
            weekTitle = "My Name and Introduction",
            weekTitleHindi = "मेरा नाम और परिचय",
            title = "Talk About Myself",
            titleHindi = "मेरे बारे में थोड़ी-सी बात",
            objective = "Combine name, age, and one favourite thing",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            targetSkillLabel = "My Mini Intro",
            estimatedMinutes = 7,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Today we put three little pieces together: your name, your age, and one thing you love!",
                hindi = "आज हम तीन छोटी बातें जोड़कर बोलेंगे: आपका नाम, आपकी उम्र और आपकी एक पसंद!",
                hinglish = "Aaj hum 3 chhoti baatein jodkar bolenge: naam, age aur ek favourite cheez!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me your name, how old you are, and one thing you love!",
                hindi = "अपना नाम, अपनी उम्र और अपनी कोई एक पसंदीदा चीज़ बताएँ!",
                hinglish = "Apna naam, age aur ek favourite cheez batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello! I am Ananya. I am five years old. I love my blue ball.",
                hindi = "नमस्ते! मेरा नाम अनन्या है। मैं पाँच साल की हूँ। मुझे मेरी नीली गेंद पसंद है।",
                hinglish = "Hello! Mera naam Ananya hai. Main 5 years ki hoon aur mujhe meri blue ball pasand hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. My name is... 2. I am ___ years old. 3. I love...",
                    hindi = "1. मेरा नाम... 2. मैं ___ साल का/की हूँ। 3. मुझे ___ पसंद है।",
                    hinglish = "1. Mera naam... 2. Main ___ years hoon. 3. Mujhe ___ pasand hai."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Nice! Want to say all three parts together in one go?",
                    hindi = "शाबाश! क्या तीनों बातें एक साथ फिर से बोलें?",
                    hinglish = "Shabash! Kya teeno baatein ek saath phir se bolein?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Give your little introduction: name, age, and one favourite thing!",
                hindi = "अपना छोटा परिचय दें: नाम, उम्र और एक पसंदीदा चीज़!",
                hinglish = "Apna mini intro do: naam, age aur ek favourite cheez!"
            ),
            speakingStructureSteps = listOf("Name / नाम", "Age / उम्र", "Favourite / पसंद"),
            evaluationCriteria = listOf("Shares at least 2 of 3 intro pieces clearly", "Uses short friendly phrases"),
            correctiveCoachingRule = "Week 1 celebration: praise completing Week 1 introduction practice without treating this as a permanent mastery badge.",
            safetyNotes = listOf("First name only; never collect location, school name, or personal details."),
            parentOfflineActivity = "Week 1 Achievement Practice: Stand tall with a family member and introduce yourself in 3 happy lines.",
            nonMasteryRule = "Week 1 achievement marks introduction practice completed — NOT a mastery badge.",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 2: People and Things Around Me ====================
        FoundationLesson(
            lessonId = "LS-06",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            lessonNumberInWeek = 1,
            weekTitle = "People and Things Around Me",
            weekTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            title = "Colours Around Me",
            titleHindi = "मेरे आस-पास के रंग",
            objective = "Name 2–3 colours and point to matching objects around",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Colour Words",
            estimatedMinutes = 5,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Look around the room! Colours are everywhere — red, blue, yellow, green!",
                hindi = "अपने आस-पास देखें! हर तरफ़ सुंदर रंग हैं — लाल, नीला, पीला, हरा!",
                hinglish = "Apne aas-paas dekho! Har jagah colours hain — red, blue, yellow, green!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "What colour can you see near you right now, and what thing has that colour?",
                hindi = "आपको अभी अपने पास कौन-सा रंग दिख रहा है और वह किस चीज़ का रंग है?",
                hinglish = "Abhi aapko apne paas kaun-sa colour dikh raha hai aur kis cheez ka hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I see a yellow banana and a blue cup.",
                hindi = "मुझे एक पीला केला और एक नीला कप दिख रहा है।",
                hinglish = "Mujhe ek yellow banana aur ek blue cup dikh raha hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'I see a [colour] [object].'",
                    hindi = "बोलें: 'यह [रंग] [चीज़] है।'",
                    hinglish = "Bolo: 'Yeh [colour] [cheez] hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Which colour is your favourite of all?",
                    hindi = "आपका सबसे मनपसंद रंग कौन-सा है?",
                    hinglish = "Aapka sabse favourite colour kaun-sa hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Name 2 things near you and tell their colours out loud!",
                hindi = "अपने पास की दो चीज़ों के नाम और उनके रंग बोलकर बताएँ!",
                hinglish = "Apne paas ki 2 cheezon ke naam aur unke colours loud batao!"
            ),
            speakingStructureSteps = listOf("Look around", "Pick colour", "Name object"),
            evaluationCriteria = listOf("Names at least 2 colours or coloured objects clearly"),
            correctiveCoachingRule = "Accept Hindi or English colour words interchangeably without penalising code-switching.",
            safetyNotes = listOf("Focus only on safe everyday colours and toys/fruits around."),
            parentOfflineActivity = "Play a 1-minute 'I Spy' colour game while walking around the room.",
            nonMasteryRule = "Lesson completion does not grant mastery automatically."
        ),
        FoundationLesson(
            lessonId = "LS-07",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            lessonNumberInWeek = 2,
            weekTitle = "People and Things Around Me",
            weekTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            title = "Animals Around Us",
            titleHindi = "हमारे आस-पास के जानवर",
            objective = "Name familiar animals and imitate or describe one sound/action",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Animal Sounds & Words",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Dogs bark, cats purr, and birds chirp! Talking about animals is super fun.",
                hindi = "कुत्ता भौंकता है, बिल्ली म्याऊँ करती है और चिड़िया चीं-चीं करती है!",
                hinglish = "Dog barks, cat says meow, aur bird chee-chee karti hai! Animals ke baare mein bolna fun hai."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Which animal do you see near your home or love in stories? What sound does it make?",
                hindi = "आपको कौन-सा जानवर या पक्षी पसंद है? वह कैसी आवाज़ निकालता है?",
                hinglish = "Aapko kaun-sa animal pasand hai aur woh kaisi aawaaz nikalta hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "The puppy is brown. It says woof-woof!",
                hindi = "कुत्ता भूरा है। वह भौं-भौं करता है!",
                hinglish = "Puppy brown hai. Woh woof-woof karta hai!"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say the animal name and make its sound!",
                    hindi = "जानवर का नाम बोलें और उसकी आवाज़ निकालें!",
                    hinglish = "Animal ka naam bolo aur uski sound nikalo!"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Is that animal big or small?",
                    hindi = "वह जानवर बड़ा है या छोटा?",
                    hinglish = "Woh animal bada hai ya chhota?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Name one animal, its sound, and whether it is big or small!",
                hindi = "एक जानवर का नाम, उसकी आवाज़ और वह बड़ा है या छोटा — यह बताएँ!",
                hinglish = "Ek animal ka naam, sound aur size batao!"
            ),
            speakingStructureSteps = listOf("Animal name", "Animal sound", "Big or small"),
            evaluationCriteria = listOf("Names an animal and adds a sound or simple describing word"),
            correctiveCoachingRule = "Playful animal sounds count as positive vocal expression — model 1 short sentence gently.",
            safetyNotes = listOf("Keep animal topics friendly and safe."),
            parentOfflineActivity = "Guess 3 animals by acting their walk and sound with Mummy or Papa.",
            nonMasteryRule = "Lesson completion reflects practice participation, not automatic mastery."
        ),
        FoundationLesson(
            lessonId = "LS-08",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            lessonNumberInWeek = 3,
            weekTitle = "People and Things Around Me",
            weekTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            title = "My Toys",
            titleHindi = "मेरे खिलौने",
            objective = "Describe two toys using simple words (big/small, soft/hard, colour)",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Describing Objects",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "We can describe toys with easy words like soft, round, big, or small.",
                hindi = "हम खिलौनों के बारे में आसान शब्दों में बता सकते हैं — जैसे नरम, गोल, बड़ा या छोटा।",
                hinglish = "Hum toys ko easy words se describe kar sakte hain — jaise soft, round, big ya small."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me about two toys you play with! Are they soft, hard, big, or small?",
                hindi = "अपने दो खिलौनों के बारे में बताएँ! वे नरम हैं या सख़्त, बड़े हैं या छोटे?",
                hinglish = "Apne 2 toys ke baare mein batao! Woh soft hain ya hard, big hain ya small?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "My teddy is soft. My ball is round.",
                hindi = "मेरा टेडी नरम है। मेरी गेंद गोल है।",
                hinglish = "Mera teddy soft hai. Meri ball round hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Try: 'My ___ is [soft/big/round].'",
                    hindi = "बोलकर देखें: 'मेरा ___ [नरम/बड़ा/गोल] है।'",
                    hinglish = "Try karo: 'Mera ___ [soft/big/round] hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Which toy do you share with friends or siblings?",
                    hindi = "आप अपना कौन-सा खिलौना सबके साथ मिलकर खेलते हैं?",
                    hinglish = "Aap kaun-sa toy sabke saath share karke khelte ho?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Pick two toys in your mind and tell one describing word for each!",
                hindi = "अपने दो खिलौनों के नाम और हर एक के बारे में एक खास बात बताएँ!",
                hinglish = "Apne 2 toys ke baare mein ek-ek describing word batao!"
            ),
            speakingStructureSteps = listOf("Toy 1 + word", "Toy 2 + word"),
            evaluationCriteria = listOf("Uses simple size, texture, or colour words for 1–2 toys"),
            correctiveCoachingRule = "Praise any single describing word first; avoid correcting multiple grammar details at once.",
            safetyNotes = listOf("Everyday playtime topics only."),
            parentOfflineActivity = "Touch two toys with your eyes closed and guess which is soft or hard out loud.",
            nonMasteryRule = "Completion is practice only, not mastery."
        ),
        FoundationLesson(
            lessonId = "LS-09",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            lessonNumberInWeek = 4,
            weekTitle = "People and Things Around Me",
            weekTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            title = "My Favourite Food",
            titleHindi = "मेरा पसंदीदा खाना",
            objective = "Name a favourite food and one simple reason why",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Food & Taste Words",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Yum! Foods can be sweet, crunchy, warm, or tasty — like dal-chawal, idli, or mango!",
                hindi = "आहा! खाना मीठा, कुरकुरा, गरम या स्वादिष्ट हो सकता है — जैसे दाल-चावल, इडली या आम!",
                hinglish = "Yum! Food sweet, crunchy ya tasty hota hai — jaise dal-chawal, idli, paratha ya mango!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "What yummy food do you love eating? Does it taste sweet, soft, or crispy?",
                hindi = "आपको खाने में क्या सबसे ज़्यादा पसंद है? उसका स्वाद कैसा होता है?",
                hinglish = "Aapko khaane mein sabse tasty kya lagta hai? Woh sweet hai ya crunchy?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I love mango. It is sweet and juicy!",
                hindi = "मुझे आम बहुत पसंद है। यह मीठा और रसीला होता है!",
                hinglish = "Mujhe mango bahut pasand hai. Yeh sweet aur tasty hota hai!"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'I like ___ because it is ___.'",
                    hindi = "बोलें: 'मुझे ___ पसंद है क्योंकि यह ___ है।'",
                    hinglish = "Bolo: 'Mujhe ___ pasand hai kyunki woh ___ hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "When do you eat it — breakfast, lunch, or snack time?",
                    hindi = "आप इसे कब खाते हैं — सुबह, दोपहर या शाम को?",
                    hinglish = "Aap isse kab khaate ho — morning, lunch ya snack time?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Name your favourite food and say one word about how it tastes!",
                hindi = "अपना पसंदीदा खाना बताएँ और उसका स्वाद कैसा लगता है यह बोलें!",
                hinglish = "Apna favourite food aur uska taste batao!"
            ),
            speakingStructureSteps = listOf("Food name", "How it tastes", "When I eat it"),
            evaluationCriteria = listOf("Names familiar food and gives one taste or reason word"),
            correctiveCoachingRule = "Never judge cultural foods or spellings; celebrate Indian dishes naturally in Hindi, Hinglish, or English.",
            safetyNotes = listOf("Never comment on body weight, dieting, or eating habits judgmentally."),
            parentOfflineActivity = "At snack time, describe one food using two happy words (e.g., warm, sweet, crunchy).",
            nonMasteryRule = "Practice completion never grants automatic mastery."
        ),
        FoundationLesson(
            lessonId = "LS-10",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 2,
            lessonNumberInWeek = 5,
            weekTitle = "People and Things Around Me",
            weekTitleHindi = "मेरे आस-पास के लोग और चीज़ें",
            title = "Describe a Picture",
            titleHindi = "तस्वीर देखकर बोलो",
            objective = "Look at a picture and name 2–3 things seen in it",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Picture Description",
            estimatedMinutes = 7,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Look closely at this picture! Let's spot what is inside — birds, trees, colours, or smiles.",
                hindi = "इस तस्वीर को ध्यान से देखें! इसमें आपको क्या-क्या दिख रहा है — चिड़िया, पेड़, रंग या मुस्कान?",
                hinglish = "Is picture ko dhyan se dekho! Ismein kya-kya dikh raha hai — bird, trees ya colours?"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Look at the picture. Tell me two or three things you see!",
                hindi = "तस्वीर देखकर बताइए — आपको इसमें दो या तीन कौन-सी चीज़ें दिख रही हैं?",
                hinglish = "Picture dekhkar batao — aapko ismein 2 ya 3 kya cheezein dikh rahi hain?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I see a little bird. I see green leaves and a bright sky.",
                hindi = "मुझे एक छोटी चिड़िया दिख रही है। मुझे हरे पत्ते और सुंदर आकाश दिख रहा है।",
                hinglish = "Mujhe ek chhoti bird dikh rahi hai. Green leaves aur bright sky bhi dikh raha hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Point and say: 'I see a...'",
                    hindi = "उँगली रखकर बोलें: 'इसमें एक ___ दिख रहा/रही है।'",
                    hinglish = "Point karke bolo: 'Ismein mujhe ek ___ dikh raha hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What colour do you see most in the picture?",
                    hindi = "इस तस्वीर में सबसे सुंदर रंग कौन-सा है?",
                    hinglish = "Is picture mein sabse achha colour kaun-sa lag raha hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Look at the picture and tell 3 things you see in your own words!",
                hindi = "तस्वीर देखकर अपने शब्दों में तीन चीज़ें बताएँ!",
                hinglish = "Picture dekhkar apne words mein 3 cheezein batao!"
            ),
            speakingStructureSteps = listOf("I see...", "Its colour", "What is happening"),
            evaluationCriteria = listOf("Identifies 2–3 visible items from the picture prompt", "Speaks audibly"),
            correctiveCoachingRule = "Give 1 gentle prompt if child spots only one item ('Nice! What else is near the tree?'); accept short phrases.",
            safetyNotes = listOf("Use only pre-bundled safe illustrations."),
            parentOfflineActivity = "Open any picture book at home and play 'Tell 3 things you see on this page!'",
            nonMasteryRule = "Picture completion is practice progress, not automatic mastery.",
            pictureDrawableKey = "little_park_bird",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 3: Expressing My Thoughts ====================
        FoundationLesson(
            lessonId = "LS-11",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            lessonNumberInWeek = 1,
            weekTitle = "Expressing My Thoughts",
            weekTitleHindi = "मेरी पसंद और मन की बात",
            title = "Things I Like",
            titleHindi = "मुझे क्या पसंद है",
            objective = "Share 2 things the child likes in simple sentences",
            targetSkillDomain = SkillDomainId.S06_THINKING,
            targetSkillLabel = "Sharing Likes",
            estimatedMinutes = 5,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Sharing what makes us happy helps friends get to know us!",
                hindi = "हमें क्या अच्छा लगता है, यह बताने से सब हमारी पसंद जान पाते हैं!",
                hinglish = "Humein kya pasand hai yeh batane se sab humein better jaan paate hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me two things you really like — a food, game, or animal!",
                hindi = "कोई दो चीज़ें बताएँ जो आपको बहुत पसंद हैं!",
                hinglish = "Koi 2 cheezein batao jo aapko bahut pasand hain!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I like mangoes and I like drawing.",
                hindi = "मुझे आम पसंद है और मुझे चित्र बनाना पसंद है।",
                hinglish = "Mujhe mangoes pasand hain aur mujhe drawing karna pasand hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'I like ___ and ___.'",
                    hindi = "बोलें: 'मुझे ___ और ___ पसंद है।'",
                    hinglish = "Bolo: 'Mujhe ___ aur ___ pasand hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Why do you like one of those?",
                    hindi = "उनमें से एक चीज़ आपको क्यों पसंद है?",
                    hinglish = "Unmein se ek cheez aapko kyun pasand hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Share 2 things you like out loud in your own words!",
                hindi = "अपनी दो पसंदीदा बातें अपने शब्दों में बोलकर बताएँ!",
                hinglish = "Apni 2 favourite cheezein apne words mein batao!"
            ),
            speakingStructureSteps = listOf("I like...", "And I also like..."),
            evaluationCriteria = listOf("Names 2 things liked", "Uses short natural phrasing"),
            correctiveCoachingRule = "Praise genuine choices; gently connect two words with 'and / और' if spoken separately.",
            safetyNotes = listOf("Keep choices positive and safe."),
            parentOfflineActivity = "During mealtime, take turns naming 2 things you liked today.",
            nonMasteryRule = "Lesson completion is practice only, not mastery."
        ),
        FoundationLesson(
            lessonId = "LS-12",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            lessonNumberInWeek = 2,
            weekTitle = "Expressing My Thoughts",
            weekTitleHindi = "मेरी पसंद और मन की बात",
            title = "Things I Don't Like",
            titleHindi = "मुझे क्या पसंद नहीं है",
            objective = "Express a gentle dislike politely (foods, noises, rainy mud)",
            targetSkillDomain = SkillDomainId.S06_THINKING,
            targetSkillLabel = "Polite Dislikes",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "It is okay not to like everything! We can say 'I don't like...' politely and calmly.",
                hindi = "हर चीज़ पसंद आना ज़रूरी नहीं! हम आराम से कह सकते हैं — 'मुझे यह पसंद नहीं है।'",
                hinglish = "Har cheez pasand aana zaroori nahi! Hum pyaar se bol sakte hain — 'Mujhe yeh pasand nahi hai.'"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Is there a food, loud sound, or rainy puddle you don't like? Tell me politely!",
                hindi = "क्या कोई सब्ज़ी, तेज़ आवाज़ या कीचड़ है जो आपको पसंद नहीं? आराम से बताएँ।",
                hinglish = "Kya koi vegetable, loud noise ya baarish ka mud hai jo aapko pasand nahi? Pyar se batao."
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I don't like very loud horns.",
                hindi = "मुझे बहुत तेज़ आवाज़ पसंद नहीं है।",
                hinglish = "Mujhe bahut loud horn ki aawaaz pasand nahi hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Try saying calmly: 'I don't like ___.'",
                    hindi = "आराम से बोलें: 'मुझे ___ पसंद नहीं है।'",
                    hinglish = "Calmly bolo: 'Mujhe ___ pasand nahi hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What do you like instead?",
                    hindi = "इसकी जगह आपको क्या अच्छा लगता है?",
                    hinglish = "Iske badle aapko kya achha lagta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Politely say one thing you don't like and one thing you like instead!",
                hindi = "प्यार से एक नापसंद चीज़ और उसकी जगह पसंद चीज़ बताएँ!",
                hinglish = "Ek cheez jo pasand nahi aur ek jo pasand hai — dono batao!"
            ),
            speakingStructureSteps = listOf("I don't like...", "I like ___ instead"),
            evaluationCriteria = listOf("Expresses a simple dislike without shouting or unkind words"),
            correctiveCoachingRule = "Never force sensitive personal topics; keep examples light (loud noises, bitter veggies, wet socks).",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Keep examples everyday and safe; never probe fears, family conflict, or distressing experiences."),
            parentOfflineActivity = "Practise saying 'No thank you, I don't like that' politely at home.",
            nonMasteryRule = "Lesson completion tracks practice only."
        ),
        FoundationLesson(
            lessonId = "LS-13",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            lessonNumberInWeek = 3,
            weekTitle = "Expressing My Thoughts",
            weekTitleHindi = "मेरी पसंद और मन की बात",
            title = "My Favourite Game",
            titleHindi = "मेरा पसंदीदा खेल",
            objective = "Name a favourite game and who the child plays it with",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Play & Sharing",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Hide-and-seek, catch, blocks, or cricket — games are more fun when we tell others about them!",
                hindi = "छुपन-छुपाई, पकड़म-पकड़ाई, ब्लॉक या क्रिकेट — खेल के बारे में बताना बहुत मज़ेदार है!",
                hinglish = "Hide-and-seek, pakdam-pakdai, blocks ya cricket — games ke baare mein bolna bahut fun hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "What is your favourite game to play? Who do you play it with?",
                hindi = "आपका सबसे पसंदीदा खेल कौन-सा है? आप यह किसके साथ खेलते हैं?",
                hinglish = "Aapka favourite game kaun-sa hai? Aap kiske saath khelte ho?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I love hide and seek. I play with my sister.",
                hindi = "मुझे छुपन-छुपाई पसंद है। मैं अपनी दीदी के साथ खेलता हूँ।",
                hinglish = "Mujhe hide-and-seek pasand hai. Main apni didi ke saath khelta hoon."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'My favourite game is ___. I play with ___.'",
                    hindi = "बोलें: 'मेरा पसंदीदा खेल ___ है। मैं ___ के साथ खेलता/खेलती हूँ।'",
                    hinglish = "Bolo: 'Mera favourite game ___ hai. Main ___ ke saath khelta/khelti hoon.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What do you do in that game — run, hide, or build?",
                    hindi = "इस खेल में आप क्या करते हैं — दौड़ते हैं, छुपते हैं या कुछ बनाते हैं?",
                    hinglish = "Is game mein kya karte hain — run, hide ya kuch build?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tell us your favourite game and one action you do while playing!",
                hindi = "अपने पसंदीदा खेल का नाम और उसमें क्या करते हैं यह बताएँ!",
                hinglish = "Apna favourite game aur usmein ek action batao!"
            ),
            speakingStructureSteps = listOf("Game name", "Who plays", "What you do"),
            evaluationCriteria = listOf("Names game and adds playmate or action"),
            correctiveCoachingRule = "Adapt Hindi verb ending naturally (खेलता/खेलती); keep coaching short and playful.",
            safetyNotes = listOf("Never ask for real friend full names or addresses."),
            parentOfflineActivity = "Invite a parent or sibling to play your favourite 5-minute game offline.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "LS-14",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            lessonNumberInWeek = 4,
            weekTitle = "Expressing My Thoughts",
            weekTitleHindi = "मेरी पसंद और मन की बात",
            title = "How I Feel",
            titleHindi = "मैं कैसा महसूस कर रहा/रही हूँ",
            objective = "Name simple everyday feelings (happy, excited, sleepy, calm)",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Feeling Words",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Sometimes we feel happy, sometimes sleepy, sometimes excited! Naming feelings helps people understand us.",
                hindi = "कभी हम खुश होते हैं, कभी थके हुए और कभी उत्साहित! मन की बात कहने से सब समझते हैं।",
                hinglish = "Kabhi hum happy hote hain, kabhi sleepy, kabhi excited! Feelings bolkar batana achha hota hai."
            ),
            coachOpening = TrilingualPromptSet(
                english = "How are you feeling right now — happy, excited, calm, or a little sleepy?",
                hindi = "अभी आप कैसा महसूस कर रहे हैं — खुश, उत्साहित, शांत या थोड़ी नींद आ रही है?",
                hinglish = "Abhi aap kaisa feel kar rahe ho — happy, excited, calm ya thoda sleepy?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I feel happy today because I played outside.",
                hindi = "मैं आज खुश हूँ क्योंकि मैंने बाहर खेला।",
                hinglish = "Main aaj happy hoon kyunki maine bahar khela."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'Today I feel [happy/excited/calm].'",
                    hindi = "बोलें: 'आज मैं [खुश/शांत/उत्साहित] हूँ।'",
                    hinglish = "Bolo: 'Aaj main [happy/excited/calm] feel kar raha/rahi hoon.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What helps you feel happy or calm?",
                    hindi = "आपको किस बात से खुशी मिलती है?",
                    hinglish = "Kis cheez se aapko happy feel hota hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tell one feeling word and one happy thing that goes with it!",
                hindi = "अपनी एक भावना बताएँ और उसकी छोटी-सी वजह बोलें!",
                hinglish = "Ek feeling word aur ek chhoti si wajah batao!"
            ),
            speakingStructureSteps = listOf("I feel...", "Because..."),
            evaluationCriteria = listOf("Names a simple feeling word clearly"),
            correctiveCoachingRule = "Accept any feeling word gently without analysing psychology or lecturing.",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Keep feeling prompts light and everyday; NEVER diagnose emotions/mental health; if child shares distress, escalate gently to a trusted adult."),
            parentOfflineActivity = "Make happy, surprised, and sleepy faces in a mirror together and name each feeling.",
            nonMasteryRule = "Lesson completion tracks practice participation only."
        ),
        FoundationLesson(
            lessonId = "LS-15",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 3,
            lessonNumberInWeek = 5,
            weekTitle = "Expressing My Thoughts",
            weekTitleHindi = "मेरी पसंद और मन की बात",
            title = "Tell Me About Your Day",
            titleHindi = "आज के दिन की बात",
            objective = "Share 1–2 simple things done today",
            targetSkillDomain = SkillDomainId.S05_STORYTELLING,
            targetSkillLabel = "My Day Story",
            estimatedMinutes = 7,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Every day has little adventures — waking up, eating tasty breakfast, playing, or drawing!",
                hindi = "हर दिन कुछ न कुछ मज़ेदार होता है — सुबह उठना, नाश्ता करना, खेलना या चित्र बनाना!",
                hinglish = "Har din kuch na kuch fun hota hai — wake up hona, tasty breakfast, play karna ya drawing!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me one fun thing you did today!",
                hindi = "आज आपने क्या मज़ेदार काम किया? मुझे बताएँ!",
                hinglish = "Aaj aapne kya fun cheez ki? Mujhe batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Today I ate poha and played with my blocks.",
                hindi = "आज मैंने पोहा खाया और ब्लॉक्स से खेला।",
                hinglish = "Aaj maine poha khaya aur blocks ke saath khela."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'Today I ___ and ___.'",
                    hindi = "बोलें: 'आज मैंने ___ किया और ___ किया।'",
                    hinglish = "Bolo: 'Aaj maine ___ kiya aur ___ kiya.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What was the best part of your day?",
                    hindi = "आज के दिन की सबसे अच्छी बात क्या थी?",
                    hinglish = "Aaj ke din ka sabse best part kya tha?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tell 2 simple things you did today from morning till now!",
                hindi = "सुबह से अब तक की दो बातें अपने शब्दों में बताएँ!",
                hinglish = "Morning se ab tak ki 2 simple baatein apne words mein batao!"
            ),
            speakingStructureSteps = listOf("First today...", "Then..."),
            evaluationCriteria = listOf("Shares 1–2 real everyday activities in simple sequence"),
            correctiveCoachingRule = "Celebrate 1-event answers too; gently invite 'and what next? / फिर क्या किया?' once.",
            safetyNotes = listOf("Never ask for real school name or daily travel route."),
            parentOfflineActivity = "Before bedtime, share 2 happy moments from today with a family member.",
            nonMasteryRule = "Lesson completion is practice only, not automatic mastery.",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 4: Listening and Responding ====================
        FoundationLesson(
            lessonId = "LS-16",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            lessonNumberInWeek = 1,
            weekTitle = "Listening and Responding",
            weekTitleHindi = "ध्यान से सुनना और जवाब देना",
            title = "Listen Carefully",
            titleHindi = "ध्यान से सुनो",
            objective = "Listen to a very short sentence and answer one direct question about it",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Careful Listening",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Great speakers are great listeners first! Listen to the little line, then answer.",
                hindi = "अच्छे वक्ता पहले ध्यान से सुनते हैं! छोटी-सी बात सुनें और फिर जवाब दें।",
                hinglish = "Achhe speakers pehle dhyan se sunte hain! Chhoti line suno aur phir answer do."
            ),
            listeningPassage = TrilingualPromptSet(
                english = "Meera has a little yellow duck.",
                hindi = "मीरा के पास एक छोटी पीली बत्तख है।",
                hinglish = "Meera ke paas ek chhoti yellow duck hai."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Listen carefully: 'Meera has a little yellow duck.' What colour is Meera's duck?",
                hindi = "ध्यान से सुनें: 'मीरा के पास एक छोटी पीली बत्तख है।' बत्तख किस रंग की है?",
                hinglish = "Dhyan se suno: 'Meera ke paas ek chhoti yellow duck hai.' Duck ka colour kya hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Meera's duck is yellow.",
                hindi = "मीरा की बत्तख पीली है।",
                hinglish = "Meera ki duck yellow hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'The duck is ___.'",
                    hindi = "बोलें: 'बत्तख ___ रंग की है।'",
                    hinglish = "Bolo: 'Duck ___ colour ki hai.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What animal does Meera have?",
                    hindi = "मीरा के पास कौन-सा खिलौना या पक्षी है?",
                    hinglish = "Meera ke paas kaun-sa animal hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tap Hear Model, listen carefully, and say what Meera has and its colour!",
                hindi = "पहले ध्यान से सुनें, फिर बताएँ मीरा के पास क्या है और उसका रंग क्या है!",
                hinglish = "Pehle dhyan se suno, phir batao Meera ke paas kya hai aur uska colour kya hai!"
            ),
            speakingStructureSteps = listOf("Listen quietly", "Spot key word", "Answer clearly"),
            evaluationCriteria = listOf("Demonstrates listening comprehension by naming duck/yellow accurately"),
            correctiveCoachingRule = "If child forgets the detail, kindly repeat the 1-line sentence once without scolding.",
            safetyNotes = listOf("Use friendly story characters only."),
            parentOfflineActivity = "Say one short 5-word sentence to your child and ask them 1 fun question about it.",
            nonMasteryRule = "Completion is practice only, not mastery."
        ),
        FoundationLesson(
            lessonId = "LS-17",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            lessonNumberInWeek = 2,
            weekTitle = "Listening and Responding",
            weekTitleHindi = "ध्यान से सुनना और जवाब देना",
            title = "Who Questions",
            titleHindi = "'कौन' वाले सवाल",
            objective = "Answer simple 'Who' questions with a person or character",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Answering Who",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "'Who' means a person or animal character — like Mummy, Teacher, or a puppy!",
                hindi = "'कौन' का मतलब किसी व्यक्ति या जानवर का नाम होता है — जैसे मम्मी, टीचर या छोटा पिल्ला!",
                hinglish = "'Who' ya 'Kaun' ka matlab kisi person ya character ka naam hota hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Who helps you get ready in the morning, or who tells you stories at home?",
                hindi = "सुबह तैयार होने में आपकी मदद कौन करता है, या घर में कहानियाँ कौन सुनाता है?",
                hinglish = "Morning mein ready hone mein kaun help karta hai, ya ghar par stories kaun sunata hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "My dadi tells me bedtime stories.",
                hindi = "मेरी दादी मुझे रात को कहानियाँ सुनाती हैं।",
                hinglish = "Meri dadi mujhe bedtime stories sunati hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Answer with who: '___ helps me...' or '___ plays with me.'",
                    hindi = "बताएँ कौन: '___ मेरी मदद करते हैं।' या '___ मेरे साथ खेलते हैं।'",
                    hinglish = "Batao kaun: '___ meri help karte hain' ya '___ mere saath khelte hain.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Who sits beside you when you draw or eat snacks?",
                    hindi = "जब आप चित्र बनाते हैं या नाश्ता करते हैं, तो आपके पास कौन बैठता है?",
                    hinglish = "Snack ya drawing ke time aapke paas kaun baithta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Answer a 'Who' question in one clear sentence!",
                hindi = "'कौन' वाले सवाल का जवाब एक पूरे वाक्य में दें!",
                hinglish = "'Kaun' wale question ka answer ek clear sentence mein do!"
            ),
            speakingStructureSteps = listOf("Hear 'Who?'", "Name a person", "Add action"),
            evaluationCriteria = listOf("Identifies a person/character clearly in response to Who"),
            correctiveCoachingRule = "Accept a single person word first ('Papa'), then model a short sentence kindly.",
            safetyNotes = listOf("Never ask for full names of real adults/children or contact details."),
            parentOfflineActivity = "Ask 3 playful 'Who' questions at dinner (e.g., 'Who cooked this? Who loves mangoes?').",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "LS-18",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            lessonNumberInWeek = 3,
            weekTitle = "Listening and Responding",
            weekTitleHindi = "ध्यान से सुनना और जवाब देना",
            title = "What Questions",
            titleHindi = "'क्या' वाले सवाल",
            objective = "Answer simple 'What' questions with an object or action",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Answering What",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "'What' asks about a thing or what you are doing — like reading a book or eating fruit!",
                hindi = "'क्या' का मतलब किसी चीज़ या काम के बारे में बताना होता है — जैसे किताब पढ़ना या फल खाना!",
                hinglish = "'What' ya 'Kya' kisi cheez ya action ke baare mein poochhta hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "What do you drink water from, and what do you use to colour a picture?",
                hindi = "आप पानी किस चीज़ से पीते हैं और चित्र में रंग किससे भरते हैं?",
                hinglish = "Aap paani kis cheez se peete ho aur picture mein colour kis se karte ho?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I drink water from a cup. I use crayons to colour.",
                hindi = "मैं कप से पानी पीता हूँ। मैं क्रेयॉन से रंग भरता हूँ।",
                hinglish = "Main cup se water peeta hoon aur crayons se colour karta hoon."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Say: 'I use ___ to ___.'",
                    hindi = "बोलें: 'मैं ___ से ___ करता/करती हूँ।'",
                    hinglish = "Bolo: 'Main ___ use karta/karti hoon.'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What do you wear on your feet when you go outside to play?",
                    hindi = "बाहर खेलने जाते समय आप पैरों में क्या पहनते हैं?",
                    hinglish = "Bahar khelne jaate time aap feet par kya pehante ho?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Answer two 'What' questions clearly in your own words!",
                hindi = "दो 'क्या' वाले सवालों के जवाब अपने शब्दों में बोलें!",
                hinglish = "Do 'Kya / What' questions ke answers apne words mein bolo!"
            ),
            speakingStructureSteps = listOf("Hear 'What?'", "Name thing/action", "Short sentence"),
            evaluationCriteria = listOf("Answers 'What' accurately with a relevant object or action"),
            correctiveCoachingRule = "Praise relevant object or action answers; adjust Hindi gender gently if modeled.",
            safetyNotes = listOf("Everyday home and play objects only."),
            parentOfflineActivity = "Hold up 3 everyday kitchen/toy items and ask 'What is this and what does it do?'",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "LS-19",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            lessonNumberInWeek = 4,
            weekTitle = "Listening and Responding",
            weekTitleHindi = "ध्यान से सुनना और जवाब देना",
            title = "Where Questions",
            titleHindi = "'कहाँ' वाले सवाल",
            objective = "Answer simple 'Where' questions using safe room/story places (on the table, in the park)",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Answering Where",
            estimatedMinutes = 6,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "'Where' tells us a place in a story or room — like on the table, under the chair, or in the park!",
                hindi = "'कहाँ' हमें जगह बताता है — जैसे मेज़ पर, कुर्सी के नीचे, या बगीचे में!",
                hinglish = "'Where' ya 'Kahan' jagah batata hai — jaise table par, bag mein, ya park mein!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Where do birds fly, and where do you keep your toys after playing?",
                hindi = "चिड़िया कहाँ उड़ती है और खेलने के बाद आप अपने खिलौने कहाँ रखते हैं?",
                hinglish = "Birds kahan fly karti hain aur khelne ke baad aap toys kahan rakhte ho?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Birds fly in the sky. My toys go in the box.",
                hindi = "चिड़िया आसमान में उड़ती है। मेरे खिलौने डिब्बे में रहते हैं।",
                hinglish = "Birds sky mein fly karti hain. Mere toys box mein rehte hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Use little place words: 'in the...', 'on the...', 'under the...'",
                    hindi = "जगह वाले शब्द बोलें: '...में', '...पर', '...के पास'",
                    hinglish = "Place words use karo: '...mein', '...par', '...ke paas'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Where do fish swim?",
                    hindi = "मछली कहाँ तैरती है?",
                    hinglish = "Fish kahan swim karti hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tell where a bird flies, where fish swim, and where your shoes stay at home!",
                hindi = "बताएँ चिड़िया कहाँ उड़ती है, मछली कहाँ तैरती है और आपके जूते कहाँ रखे जाते हैं!",
                hinglish = "Batao bird kahan fly karti hai, fish kahan aur aapke shoes ghar mein kahan rakhe jaate hain!"
            ),
            speakingStructureSteps = listOf("Hear 'Where?'", "Pick place word", "Say short line"),
            evaluationCriteria = listOf("Uses safe positional/story place phrases like in/on/sky/box/park"),
            correctiveCoachingRule = "Celebrate clear place words ('in box', 'आसमान में'); never ask for real home street/city address.",
            safetyNotes = listOf("CRITICAL SAFETY RULE: NEVER ask for the child's home address, street, city, landmark, or real school location — use ONLY safe generic rooms, boxes, sky, water, or park."),
            parentOfflineActivity = "Hide a small toy in a safe room spot ('on the chair', 'in the basket') and ask 'Where is it?'",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "LS-20",
            academyStage = CurriculumStage.EARLY_EXPLORERS,
            weekNumber = 4,
            lessonNumberInWeek = 5,
            weekTitle = "Listening and Responding",
            weekTitleHindi = "ध्यान से सुनना और जवाब देना",
            title = "My Little Conversation",
            titleHindi = "मेरी छोटी-सी बातचीत",
            objective = "Review familiar communication, careful listening, and answering one question calmly",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Week 4 Review Chat",
            estimatedMinutes = 8,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "You have practised 4 wonderful weeks! Today let's have a tiny friendly conversation: listen, answer, and share one favourite thing.",
                hindi = "आपने पूरे 4 हफ़्तों का प्यारा अभ्यास किया! आज छोटी-सी बातचीत करें: सुनें, जवाब दें और अपनी एक पसंद बताएँ।",
                hinglish = "Aapne 4 weeks ki mast practice ki! Aaj ek chhoti si conversation karein: suno, answer do aur ek favourite cheez batao."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Hello! What is your name, and what did you enjoy learning most — colours, animals, or toys?",
                hindi = "नमस्ते! आपका नाम क्या है और आपको क्या बोलना सबसे अच्छा लगा — रंग, जानवर या खिलौने?",
                hinglish = "Hello! Aapka naam kya hai aur aapko sabse zyada kya pasand aaya — colours, animals ya toys?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello! I am Kabir. I like blue cars and stories.",
                hindi = "नमस्ते! मेरा नाम कबीर है। मुझे नीली गाड़ी और कहानियाँ पसंद हैं।",
                hinglish = "Hello! Mera naam Kabir hai. Mujhe blue cars aur stories pasand hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Say hello + name. 2. Answer one question. 3. Share one favourite thing!",
                    hindi = "1. नमस्ते और नाम बोलें। 2. एक सवाल का जवाब दें। 3. अपनी एक पसंद बताएँ!",
                    hinglish = "1. Hello + naam bolo. 2. Ek question ka answer do. 3. Ek favourite cheez batao!"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Who can you chat with at home tonight?",
                    hindi = "आज घर में आप किसके साथ यह बातचीत करेंगे?",
                    hinglish = "Aaj ghar par aap kiske saath yeh chat karoge?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Share a friendly 2-to-3-line mini conversation in your own voice!",
                hindi = "अपनी प्यारी आवाज़ में 2–3 छोटे वाक्यों में छोटी बातचीत करें!",
                hinglish = "Apni voice mein 2–3 short lines ki mini conversation share karo!"
            ),
            speakingStructureSteps = listOf("Greet", "Listen & answer", "Share favourite"),
            evaluationCriteria = listOf("Responds calmly to familiar questions", "Separates Imitation, Guided, and Independent turns honestly"),
            correctiveCoachingRule = "Week 4 review checks comfortable communication and listening/responding opportunities — never rush pauses and give max 1 gentle suggestion.",
            safetyNotes = listOf("AI remains a friendly practice tool, never a real human friend; no address/school/phone details."),
            parentOfflineActivity = "Week 4 Family Conversation: Have a 2-minute tea/snack chat taking turns asking Who, What, and Where!",
            nonMasteryRule = "Week 4 target opportunities are practice reviews — NEVER automatically award mastery solely for finishing all 20 lessons.",
            isWeeklyReviewOrShowcase = true
        )
    )
}
