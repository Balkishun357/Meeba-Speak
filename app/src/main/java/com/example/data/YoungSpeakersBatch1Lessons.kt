package com.example.data

import com.example.data.CurriculumStageConfig.CurriculumStage

/**
 * Section B — Young Speakers (Ages 7–10, 10–15 min/session)
 * Content Batch 1: Weeks 1–4 (Lessons YS-01 through YS-20)
 * Aligned across English, Hindi (Devanagari), and Hinglish.
 */
object YoungSpeakersBatch1Lessons {

    val weekSummaries: List<FoundationWeekSummary> = listOf(
        FoundationWeekSummary(
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            themeTitle = "Introducing Myself",
            themeTitleHindi = "मेरा परिचय",
            milestoneNote = "Week 1 practice: name, family relationships (non-intrusive), interests, daily routine, and 4–5 sentence intro.",
            completionIsNotMasteryNote = "Finishing Week 1 records practice progress, not an automatic mastery badge."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            themeTitle = "Describing People, Objects and Places",
            themeTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            milestoneNote = "Week 2 practice: structured 3-part descriptions of a person, object, animal, safe place, and picture.",
            completionIsNotMasteryNote = "Evidence distinguishes Imitation, Guided, and Independent delivery honestly."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            themeTitle = "Expressing Opinions and Experiences",
            themeTitleHindi = "मेरी राय और अनुभव",
            milestoneNote = "Week 3 practice: sharing likes/dislikes, giving reasons with 'because/क्योंकि', personal events, feelings, and extended speaking.",
            completionIsNotMasteryNote = "Keep feedback focused on 1–2 practical tips without judging personality or accent."
        ),
        FoundationWeekSummary(
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            themeTitle = "Questions and Conversation",
            themeTitleHindi = "सवाल-जवाब और बातचीत",
            milestoneNote = "Week 4 review: active listening ('Rohan went to the park'), asking good questions, complete answers, follow-ups, and mini conversation challenge.",
            completionIsNotMasteryNote = "Week 4 outcomes represent target opportunities, never guaranteed automatic mastery."
        )
    )

    val lessons: List<FoundationLesson> = listOf(
        // ==================== WEEK 1: Introducing Myself ====================
        FoundationLesson(
            lessonId = "YS-01",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            lessonNumberInWeek = 1,
            weekTitle = "Introducing Myself",
            weekTitleHindi = "मेरा परिचय",
            title = "Introducing Myself",
            titleHindi = "मेरा परिचय",
            objective = "Introduce self in 3–4 clear, complete sentences",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            targetSkillLabel = "Self-Introduction",
            estimatedMinutes = 10,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "A confident introduction has three simple parts: greeting + name, age/class, and something you enjoy.",
                hindi = "एक अच्छा परिचय तीन आसान हिस्सों में होता है: नमस्ते और नाम, उम्र या कक्षा, और आपकी कोई एक पसंद।",
                hinglish = "Ek clear intro ke 3 simple parts hote hain: hello + naam, age/class, aur ek pasand ki cheez."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Hello! Practise introducing yourself in 3 or 4 clear sentences.",
                hindi = "नमस्ते! अपना परिचय 3 या 4 साफ़ वाक्यों में बोलकर अभ्यास करें।",
                hinglish = "Hello! Apna introduction 3–4 clear sentences mein bolkar practise karo."
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello! My name is Diya. I am eight years old and I am in Class 3. I love reading adventure books.",
                hindi = "नमस्ते! मेरा नाम दिया है। मैं आठ साल की हूँ और कक्षा 3 में पढ़ती हूँ। मुझे कहानियों की किताबें पढ़ना बहुत पसंद है।",
                hinglish = "Hello! Mera naam Diya hai. Main 8 years ki hoon aur Class 3 mein hoon. Mujhe story books padhna pasand hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Use these cues: 1) Greeting + Name, 2) Age/Class, 3) One hobby or favourite activity.",
                    hindi = "इन संकेतों से बोलें: 1) नमस्ते + नाम, 2) उम्र/कक्षा, 3) एक शौक या पसंद।",
                    hinglish = "In cues se bolo: 1) Hello + Naam, 2) Age/Class, 3) Ek hobby."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Could you try adding one word about why you enjoy that hobby?",
                    hindi = "क्या आप एक छोटा वाक्य जोड़ सकते हैं कि आपको वह शौक क्यों पसंद है?",
                    hinglish = "Kya aap ek line add kar sakte ho ki woh hobby kyun pasand hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Introduce yourself in 3–4 smooth sentences without looking at notes.",
                hindi = "बिना देखे 3–4 साफ़ वाक्यों में अपना परिचय बोलें।",
                hinglish = "Bina dekhe 3–4 clear sentences mein apna poora intro do!"
            ),
            speakingStructureSteps = listOf("Greeting + Name", "Age / Class", "Something I enjoy"),
            evaluationCriteria = listOf("Task completion (3–4 sentences)", "Sentence clarity", "Steady tone"),
            correctiveCoachingRule = "Give 1–2 suggestions max (e.g., speak in full sentences rather than single words); never ask for school name or home address.",
            safetyNotes = listOf("Use first name and class/grade only — never ask for full name, school name, address, or phone."),
            parentOfflineActivity = "Practise introducing yourself politely to a visiting relative or family friend.",
            nonMasteryRule = "Lesson completion alone does not grant mastery; independent multi-occasion evidence is required."
        ),
        FoundationLesson(
            lessonId = "YS-02",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            lessonNumberInWeek = 2,
            weekTitle = "Introducing Myself",
            weekTitleHindi = "मेरा परिचय",
            title = "My Family and My Relationships",
            titleHindi = "मेरा परिवार और मेरे रिश्ते",
            objective = "Share 3–4 positive sentences about family/caregivers and a shared activity",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Family Stories",
            estimatedMinutes = 10,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "When talking about family or loved ones, share who they are and one happy moment you share together.",
                hindi = "परिवार के बारे में बोलते समय बताएँ कि घर में कौन-कौन है और आप सब मिलकर क्या मज़ेदार करते हैं।",
                hinglish = "Family ke baare mein bolte time batao kaun-kaun hain aur aap saath mein kya fun karte ho."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me about 2 or 3 people in your family and one fun thing you enjoy doing together!",
                hindi = "अपने परिवार के 2 या 3 लोगों के बारे में बताएँ और साथ में किया जाने वाला एक मज़ेदार काम बताइए!",
                hinglish = "Apni family ke 2–3 logon ke baare mein batao aur ek fun cheez jo aap saath mein karte ho!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "There are four people in my home. My papa cooks tasty dosas on Sundays, and my younger brother helps set the plates.",
                hindi = "मेरे घर में चार लोग हैं। रविवार को पापा स्वादिष्ट डोसा बनाते हैं और मेरा छोटा भाई थालियाँ लगाने में मदद करता है।",
                hinglish = "Mere ghar mein 4 log hain. Sunday ko papa tasty dosa banate hain aur mera bhai plates lagane mein help karta hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Who lives at home, 2. One thing someone loves doing, 3. Something you do together.",
                    hindi = "1. घर में कौन-कौन है, 2. किसी की एक पसंद, 3. साथ में क्या मज़ेदार करते हैं।",
                    hinglish = "1. Ghar mein kaun hai, 2. Kisi ki ek pasand, 3. Saath mein kya karte ho."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What is your favourite weekend moment with your family?",
                    hindi = "छुट्टी के दिन परिवार के साथ आपका सबसे अच्छा समय कौन-सा होता है?",
                    hinglish = "Weekend par family ke saath aapka favourite moment kya hota hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Share 3–4 clear sentences about your family and a favourite shared activity.",
                hindi = "अपने परिवार और साथ में किए जाने वाले एक काम पर 3–4 साफ़ वाक्य बोलें।",
                hinglish = "Apni family aur ek shared activity par 3–4 clear sentences bolo."
            ),
            speakingStructureSteps = listOf("Who is in my home", "One special trait", "Something we do together"),
            evaluationCriteria = listOf("Clear full sentences", "Concrete detail about a shared activity"),
            correctiveCoachingRule = "Honour every family form respectfully; never probe private household matters or absences.",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Keep focus warm and non-intrusive; never ask for family full names, jobs, income, or address."),
            parentOfflineActivity = "Ask a parent or grandparent to tell you one short story from when they were your age.",
            nonMasteryRule = "Completion is practice evidence, not automatic mastery."
        ),
        FoundationLesson(
            lessonId = "YS-03",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            lessonNumberInWeek = 3,
            weekTitle = "Introducing Myself",
            weekTitleHindi = "मेरा परिचय",
            title = "My Interests and Hobbies",
            titleHindi = "मेरी रुचियाँ और शौक",
            objective = "Explain two hobbies and say what makes them enjoyable",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Hobbies & Interests",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Talking about hobbies comes alive when you share what you do, when you do it, and why it feels fun!",
                hindi = "जब हम अपने शौक के साथ यह भी बताते हैं कि वह कब करते हैं और क्यों अच्छा लगता है, तो बात और रोचक बनती है!",
                hinglish = "Apne hobbies ke saath jab hum yeh batate hain ki kab karte hain aur kyun mazaa aata hai, toh talk engaging banti hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "What are one or two hobbies you enjoy in your free time?",
                hindi = "खाली समय में आपको कौन-से एक या दो काम करना सबसे ज़्यादा पसंद है?",
                hinglish = "Free time mein aapko kaun se 1 ya 2 hobbies sabse zyada pasand hain?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "My favourite hobby is sketching animals. I draw after homework because it helps me feel creative.",
                hindi = "मेरा पसंदीदा शौक जानवरों के चित्र बनाना है। मैं पढ़ाई के बाद चित्र बनाती हूँ क्योंकि इसमें बहुत मज़ा आता है।",
                hinglish = "Mera favourite hobby animals sketch karna hai. Homework ke baad main draw karta hoon kyunki ismein bahut mazaa aata hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Name hobby -> When you practise -> Why you enjoy it.",
                    hindi = "शौक का नाम -> कब करते हैं -> क्यों पसंद है।",
                    hinglish = "Hobby ka naam -> Kab karte ho -> Kyun pasand hai."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What was the coolest thing you made or learned in your hobby?",
                    hindi = "अपने शौक में आपने सबसे मज़ेदार चीज़ क्या बनाई या सीखी है?",
                    hinglish = "Apni hobby mein aapne sabse cool cheez kya banayi ya seekhi?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Talk for 20–30 seconds about one or two of your favourite hobbies and why you love them.",
                hindi = "20–30 सेकंड तक अपने 1–2 शौक और वे आपको क्यों पसंद हैं, यह साफ़ बोलें।",
                hinglish = "20–30 seconds ke liye apni 1–2 hobbies aur reason clearly bolo."
            ),
            speakingStructureSteps = listOf("Name hobby", "When I do it", "One example / why"),
            evaluationCriteria = listOf("Explains hobby with at least one reason or detail", "Maintains steady clarity"),
            correctiveCoachingRule = "Encourage adding one 'because / क्योंकि' detail; limit suggestions to 1–2 points.",
            safetyNotes = listOf("Focus on safe hobbies (art, sport, reading, music, puzzles, gardening)."),
            parentOfflineActivity = "Teach a family member 2 simple steps of your favourite hobby.",
            nonMasteryRule = "Lesson completion tracks practice only."
        ),
        FoundationLesson(
            lessonId = "YS-04",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            lessonNumberInWeek = 4,
            weekTitle = "Introducing Myself",
            weekTitleHindi = "मेरा परिचय",
            title = "My Daily Routine",
            titleHindi = "मेरी दिनचर्या",
            objective = "Sequence 4 daily activities using time order words (First, Then, Next, Finally)",
            targetSkillDomain = SkillDomainId.S02_FLUENCY,
            targetSkillLabel = "Time Sequencing",
            estimatedMinutes = 12,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Order words like First, Then, After that, and Finally make any story easy to follow!",
                hindi = "'पहले', 'फिर', 'उसके बाद' और 'आख़िर में' जैसे शब्द हमारी बात को साफ़ और क्रम में रखते हैं!",
                hinglish = "'First / Pehle', 'Then / Phir', 'After that', aur 'Finally' words humari baat ko easy banate hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Walk me through your usual day from morning to evening in 4 short steps!",
                hindi = "सुबह उठने से लेकर शाम तक की अपनी दिनचर्या 4 छोटे कदमों में बताएँ!",
                hinglish = "Morning se evening tak apna daily routine 4 simple steps mein batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "First, I wake up at seven and brush my teeth. Then I eat breakfast and get ready. In the afternoon, I play outside. Finally, I read a story before sleep.",
                hindi = "पहले मैं सुबह सात बजे उठकर ब्रश करता हूँ। फिर नाश्ता करके तैयार होता हूँ। शाम को मैं बाहर खेलता हूँ। आख़िर में सोने से पहले कहानी पढ़ता हूँ।",
                hinglish = "Pehle main morning mein brush karke breakfast karta hoon. Phir main ready hota hoon. Sham ko bahar khelta hoon, aur finally sone se pehle story padhta hoon."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Morning (First...) -> Afternoon (Then...) -> Evening (Next...) -> Night (Finally...)",
                    hindi = "सुबह (पहले...) -> दोपहर (फिर...) -> शाम (उसके बाद...) -> रात (आख़िर में...)",
                    hinglish = "Morning (First...) -> Afternoon (Then...) -> Evening (Next...) -> Night (Finally...)"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Which part of your routine do you enjoy the most?",
                    hindi = "आपकी दिनचर्या का कौन-सा समय आपको सबसे अच्छा लगता है?",
                    hinglish = "Aapke routine ka sabse best part kaun-sa hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Describe your daily routine in order using First, Then, Next, and Finally!",
                hindi = "'पहले, फिर, उसके बाद और आख़िर में' का उपयोग करते हुए अपनी दिनचर्या सुनाएँ!",
                hinglish = "First, Then, Next, Finally use karke apna daily routine sunao!"
            ),
            speakingStructureSteps = listOf("First (Morning)", "Then (Daytime)", "Next (Evening)", "Finally (Night)"),
            evaluationCriteria = listOf("Logical time sequence", "Uses 2+ linking sequence words smoothly"),
            correctiveCoachingRule = "Reward clear ordering; if sequence words are missing, suggest adding 'First' and 'Then' next time.",
            safetyNotes = listOf("Never ask for real school name, bus route, or home timing details."),
            parentOfflineActivity = "Help plan tomorrow's weekend morning out loud in 3 steps: First, Then, Finally.",
            nonMasteryRule = "Practice completion is not automatic mastery."
        ),
        FoundationLesson(
            lessonId = "YS-05",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 1,
            lessonNumberInWeek = 5,
            weekTitle = "Introducing Myself",
            weekTitleHindi = "मेरा परिचय",
            title = "My Complete Introduction",
            titleHindi = "मेरा पूरा परिचय",
            objective = "Deliver a cohesive 4–5 sentence self-introduction combining name, family, hobbies, and routine",
            targetSkillDomain = SkillDomainId.S08_PUBLIC_SPEAKING,
            targetSkillLabel = "Structured Introduction",
            estimatedMinutes = 14,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Today is your Week 1 showcase! Bring together your name, family, favourite hobby, and one daily habit smoothly.",
                hindi = "आज पहले सप्ताह का विशेष अभ्यास है! अपना नाम, परिवार, शौक और दिन की एक आदत जोड़कर आत्मविश्वास से बोलें।",
                hinglish = "Aaj Week 1 showcase hai! Apna naam, family, hobby aur daily habit ko 4–5 clear lines mein jodo."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Imagine greeting a new group at an activity club. Give your complete 4–5 sentence introduction!",
                hindi = "सोचिए आप किसी नई गतिविधि समूह में मिल रहे हैं। 4–5 वाक्यों में अपना पूरा परिचय दीजिए!",
                hinglish = "Socho aap ek activity club mein sabse mil rahe ho. 4–5 sentences mein apna complete intro do!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello everyone! My name is Rohan and I am nine years old. I live with my parents and my dadi. I love cycling in the evening, and every morning I start my day by watering our plants.",
                hindi = "नमस्ते! मेरा नाम रोहन है और मैं नौ साल का हूँ। मैं अपने माता-पिता और दादी के साथ रहता हूँ। मुझे शाम को साइकिल चलाना पसंद है और हर सुबह मैं पौधों को पानी देता हूँ।",
                hinglish = "Hello everyone! Mera naam Rohan hai aur main 9 years ka hoon. Main apni family ke saath rehta hoon. Mujhe evening mein cycling pasand hai aur har morning main plants ko water deta hoon."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Hello + Name/Age  2. Family  3. Hobby  4. Daily habit  5. Smile & thank you",
                    hindi = "1. नमस्ते + नाम/उम्र  2. परिवार  3. शौक  4. दिनचर्या की एक बात  5. धन्यवाद",
                    hinglish = "1. Hello + Naam/Age  2. Family  3. Hobby  4. Daily habit  5. Thank you"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Did you pause briefly between your ideas so listeners could follow easily?",
                    hindi = "क्या आपने हर बात के बीच छोटा-सा विराम लिया ताकि सुनने वाले आसानी से समझ सकें?",
                    hinglish = "Kya aapne har idea ke beech chhota pause liya?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Deliver your complete 4–5 sentence introduction with a calm voice and clear ending!",
                hindi = "शांत आवाज़ और साफ़ समापन के साथ अपना 4–5 वाक्यों का पूरा परिचय दें!",
                hinglish = "Calm voice aur clear ending ke saath apna 4–5 sentence introduction deliver karo!"
            ),
            speakingStructureSteps = listOf("Greeting + Name", "Home / Family", "Hobby", "Daily habit", "Polite closing"),
            evaluationCriteria = listOf("Cohesive 4–5 sentence structure", "Clarity & natural pacing", "Polite closing"),
            correctiveCoachingRule = "Celebrate effort and clear organization; give 1 priority tip only; keep personal safety boundaries.",
            safetyNotes = listOf("Never share full name, school address, phone number, or home street."),
            parentOfflineActivity = "Week 1 Showcase: Deliver your 4–5 sentence introduction to two family members.",
            nonMasteryRule = "Week 1 showcase tracks practice completion, never automatic mastery.",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 2: Describing People, Objects and Places ====================
        FoundationLesson(
            lessonId = "YS-06",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            lessonNumberInWeek = 1,
            weekTitle = "Describing People, Objects and Places",
            weekTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            title = "Describing a Person",
            titleHindi = "किसी व्यक्ति का वर्णन",
            objective = "Describe a helpful community helper or family member kindly using actions and traits",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Respectful Description",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Good descriptions tell who the person is, what they do, and one kind thing you notice about them — without commenting on body or appearance unfairly!",
                hindi = "अच्छा वर्णन बताता है कि वह व्यक्ति कौन हैं, क्या करते हैं और उनकी कौन-सी अच्छी आदत या काम आपको पसंद है।",
                hinglish = "Achha description batata hai woh kaun hain, kya karte hain aur unki ek kind habit kya hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Describe a helpful person you admire — like a grandparent, coach, librarian, or friend!",
                hindi = "किसी ऐसे व्यक्ति के बारे में बताइए जिनकी मदद या काम आपको पसंद है — जैसे दादा-दादी, कोच या दोस्त!",
                hinglish = "Kisi helpful person ke baare mein batao jinhe aap admire karte ho — jaise grandparent, coach ya friend!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "My grandfather is very patient. He wears round glasses and loves gardening. Every evening he teaches me the names of flowers.",
                hindi = "मेरे दादाजी बहुत शांत और धैर्यवान हैं। उन्हें बाग़वानी करना पसंद है। हर शाम वे मुझे फूलों के नाम सिखाते हैं।",
                hinglish = "Mere dadaji bahut patient hain. Unhein gardening pasand hai aur har evening woh mujhe flowers ke naam sikhate hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Who they are  2. One helpful thing they do  3. One quality or habit you appreciate",
                    hindi = "1. वे कौन हैं  2. वे क्या अच्छा काम करते हैं  3. उनकी एक अच्छी आदत",
                    hinglish = "1. Woh kaun hain  2. Kya helpful kaam karte hain  3. Unki ek achhi habit"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What is one thing you have learned from this person?",
                    hindi = "आपने उनसे कौन-सी अच्छी बात सीखी है?",
                    hinglish = "Aapne unse kaun si ek achhi baat seekhi hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Describe a person you appreciate in 3–4 respectful sentences focusing on actions and kindness!",
                hindi = "किसी ऐसे व्यक्ति के बारे में 3–4 आदरपूर्ण वाक्य बोलें जो उनके काम और स्वभाव को दिखाएँ!",
                hinglish = "Kisi person ko 3–4 respectful sentences mein describe karo!"
            ),
            speakingStructureSteps = listOf("Who they are", "What they do", "Kind habit / quality"),
            evaluationCriteria = listOf("Uses respectful describing words", "Includes one concrete action or example"),
            correctiveCoachingRule = "Guide descriptions toward actions, kindness, and hobbies — gently redirect away from teasing appearance.",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Keep descriptions respectful (no body-shaming or stereotypes) and avoid real full names/phone numbers."),
            parentOfflineActivity = "Say one appreciative sentence out loud to someone who helped you today.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-07",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            lessonNumberInWeek = 2,
            weekTitle = "Describing People, Objects and Places",
            weekTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            title = "Describing an Object",
            titleHindi = "किसी वस्तु का वर्णन",
            objective = "Describe an everyday object using look, material/feel, and use",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "3-Detail Object Talk",
            estimatedMinutes = 10,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "A crisp object description covers 3 clues: what it looks like, how it feels, and how we use it!",
                hindi = "किसी भी चीज़ का बढ़िया वर्णन 3 बातों से बनता है: वह कैसी दिखती है, कैसी लगती है और किस काम आती है!",
                hinglish = "Object describe karne ke 3 easy clues hain: colour/shape, feel, aur uska use!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Pick an everyday object nearby — like your water bottle, pencil box, or cricket bat — and describe it in 3 clues!",
                hindi = "अपने पास की कोई एक चीज़ चुनें — जैसे पानी की बोतल, पेंसिल बॉक्स या बैट — और उसकी 3 बातें बताएँ!",
                hinglish = "Apne paas se ek object choose karo — jaise water bottle, pencil box ya cricket bat — aur 3 clues batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "This is my steel water bottle. It is blue with a small star sticker. It keeps my water cool all day.",
                hindi = "यह मेरी स्टील की पानी की बोतल है। यह नीले रंग की है और इस पर एक तारे का स्टिकर है। इसमें पानी ठंडा रहता है।",
                hinglish = "Yeh meri steel water bottle hai. Yeh blue colour ki hai aur is par star sticker hai. Ismein paani cool rehta hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Name & colour  2. Shape or material  3. How you use it",
                    hindi = "1. नाम और रंग  2. आकार या किससे बनी है  3. इसका उपयोग",
                    hinglish = "1. Naam & colour  2. Shape ya material  3. Use"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "If someone closed their eyes, what clue would help them guess this object fastest?",
                    hindi = "अगर कोई आँखें बंद कर ले, तो कौन-सा संकेत सुनकर वह इस चीज़ को तुरंत पहचान लेगा?",
                    hinglish = "Eyes close karke kaun-sa clue sunke koi yeh object turant guess kar lega?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Describe one everyday object in 3–4 clear sentences without leaving out how it is used.",
                hindi = "किसी एक चीज़ का रंग, आकार और उपयोग बताते हुए 3–4 साफ़ वाक्य बोलें।",
                hinglish = "Ek object ko colour, feel aur use ke saath 3–4 clear sentences mein describe karo."
            ),
            speakingStructureSteps = listOf("Look (Colour/Shape)", "Feel / Material", "What it does"),
            evaluationCriteria = listOf("Includes at least 2 distinct attributes + function", "Clear sentence structure"),
            correctiveCoachingRule = "Give max 1 vocabulary or sentence-joining tip (e.g., try combining two short words cleanly).",
            safetyNotes = listOf("Safe household/classroom objects only."),
            parentOfflineActivity = "Play 'Mystery Bag': put one kitchen spoon or toy in a cloth bag and describe it by touch!",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-08",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            lessonNumberInWeek = 3,
            weekTitle = "Describing People, Objects and Places",
            weekTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            title = "Describing an Animal",
            titleHindi = "किसी जानवर का वर्णन",
            objective = "Describe an animal's appearance, habitat, and one interesting habit",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Animal Fact Talk",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "From peacocks to elephants, every animal has special features and habits we can share clearly!",
                hindi = "मोर से लेकर हाथी तक, हर जानवर और पक्षी की अनोखी आदतें होती हैं जिन्हें हम रोचक ढंग से बता सकते हैं!",
                hinglish = "Peacock se elephant tak, har animal ke special features aur habits hum clearly bata sakte hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Choose an animal or bird you find amazing! What does it look like, where does it live, and what does it do?",
                hindi = "अपना कोई पसंदीदा जानवर या पक्षी चुनें! वह कैसा दिखता है, कहाँ रहता है और क्या खास करता है?",
                hinglish = "Ek amazing animal ya bird choose karo! Woh kaisa dikhta hai, kahan rehta hai aur kya karta hai?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "The peacock is India's national bird. It has colourful blue and green feathers. When dark clouds arrive, it spreads its feathers and dances.",
                hindi = "मोर हमारा राष्ट्रीय पक्षी है। इसके रंग-बिरंगे नीले और हरे पंख होते हैं। बारिश के बादल आने पर यह अपने सुंदर पंख फैलाकर नाचता है।",
                hinglish = "Peacock India ka national bird hai. Iske colourful blue-green feathers hote hain. Baarish ke time yeh feathers spread karke dance karta hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Animal name  2. What it looks like  3. Where it lives / what it eats or does",
                    hindi = "1. नाम  2. कैसा दिखता है  3. कहाँ रहता है और क्या करता है",
                    hinglish = "1. Animal naam  2. Appearance  3. Habitat ya fun habit"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What makes this animal special compared to other animals?",
                    hindi = "बाकी जानवरों से इसमें कौन-सी बात सबसे खास लगती है?",
                    hinglish = "Doosre animals se ismein kya sabse special lagta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Give a 4-sentence mini talk about your chosen animal!",
                hindi = "अपने चुने हुए जानवर या पक्षी पर 4 वाक्यों की छोटी प्रस्तुति दें!",
                hinglish = "Apne favourite animal par 4 sentences ka mini talk do!"
            ),
            speakingStructureSteps = listOf("Name + Type", "Features", "Habitat", "Special habit"),
            evaluationCriteria = listOf("Covers look + habitat/habit clearly", "Engaging descriptive words"),
            correctiveCoachingRule = "Never deduct points for imperfect animal trivia — evaluate clear spoken description.",
            safetyNotes = listOf("Encourage curiosity and kindness toward animals."),
            parentOfflineActivity = "Pick an animal in a story or picture and give 3 quick clues so your family can guess it.",
            nonMasteryRule = "Lesson completion tracks practice only."
        ),
        FoundationLesson(
            lessonId = "YS-09",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            lessonNumberInWeek = 4,
            weekTitle = "Describing People, Objects and Places",
            weekTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            title = "Describing a Place",
            titleHindi = "किसी जगह का वर्णन",
            objective = "Describe a safe familiar or imaginary place using sights, sounds, and activities",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            targetSkillLabel = "Place & Senses",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "To paint a picture with words about a park, library, beach, or market, share what you see, hear, and do there!",
                hindi = "बगीचे, पुस्तकालय या समुद्र किनारे जैसी किसी जगह का वर्णन करने के लिए बताएँ कि वहाँ क्या दिखता है, क्या सुनाई देता है और आप वहाँ क्या करते हैं!",
                hinglish = "Park, library ya beach jaisi place ko describe karne ke liye batao wahan kya dikhta hai, kya sunai deta hai aur aap kya karte ho!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Think of a fun place like a park, a library, or a rainy garden. Describe what you see and do there!",
                hindi = "किसी मज़ेदार जगह के बारे में सोचें — जैसे बगीचा, पुस्तकालय या मेला। वहाँ आपको क्या दिखता है और आप क्या करते हैं?",
                hinglish = "Kisi fun place ke baare mein socho — jaise park, library ya beach. Wahan kya dikhta hai aur aap kya karte ho?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I love visiting the neighbourhood park in the evening. I see tall green trees and bright swings. I hear birds chirping while children play.",
                hindi = "मुझे शाम को बगीचे में जाना बहुत अच्छा लगता है। वहाँ ऊँचे हरे पेड़ और रंगीन झूले हैं। बच्चों के खेलने के साथ चिड़ियों की चहचहाहट सुनाई देती है।",
                hinglish = "Mujhe evening mein park jaana pasand hai. Wahan green trees aur swings hain, aur birds ki aawaaz sunai deti hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Name of the place (generic, e.g., park/library)  2. Two things you see  3. What you hear or do there",
                    hindi = "1. जगह (जैसे बगीचा/पुस्तकालय)  2. दो चीज़ें जो दिखती हैं  3. वहाँ की आवाज़ या गतिविधि",
                    hinglish = "1. Place (park/library)  2. Kya dikhta hai  3. Kya sound sunai deti hai ya kya karte ho"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What makes that place feel peaceful or exciting?",
                    hindi = "उस जगह पर जाकर आपको शांत या उत्साहित क्यों महसूस होता है?",
                    hinglish = "Us jagah par jaakar peaceful ya exciting kyun lagta hai?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Describe a park, library, beach, or dream treehouse in 4 vivid sentences!",
                hindi = "बगीचे, पुस्तकालय या अपनी मनपसंद काल्पनिक जगह पर 4 सुंदर वाक्य बोलें!",
                hinglish = "Park, library ya apni dream place ko 4 clear sentences mein describe karo!"
            ),
            speakingStructureSteps = listOf("Place type", "What I see", "What I hear", "What I do"),
            evaluationCriteria = listOf("Includes sensory details (sight/sound/action)", "Organized flow"),
            correctiveCoachingRule = "Give 1 gentle tip if sensory words are sparse (e.g., ask what sound they hear there).",
            safetyNotes = listOf("CRITICAL SAFETY RULE: Do NOT ask for exact home address, street, pincode, real school name, or exact real-world location; use general place types like 'a park' or 'a library'."),
            parentOfflineActivity = "Sit on a balcony or look out a window for 30 seconds and describe 2 sights and 1 sound.",
            nonMasteryRule = "Completion tracks practice only, not mastery."
        ),
        FoundationLesson(
            lessonId = "YS-10",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 2,
            lessonNumberInWeek = 5,
            weekTitle = "Describing People, Objects and Places",
            weekTitleHindi = "लोगों, चीज़ों और जगहों का वर्णन",
            title = "Picture Description Challenge",
            titleHindi = "तस्वीर देखकर वर्णन करो",
            objective = "Describe what is happening in an age-appropriate picture using Who, What, and Where",
            targetSkillDomain = SkillDomainId.S04_AUDIENCE_CONNECTION,
            targetSkillLabel = "Picture Storytelling",
            estimatedMinutes = 13,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Look closely at the picture! Start with the big scene, name who is in it, and guess one fun thing happening.",
                hindi = "तस्वीर को ध्यान से देखें! पहले पूरी जगह बताएँ, फिर कौन-कौन है और क्या मज़ेदार हो रहा है यह सुनाएँ।",
                hinglish = "Picture ko dhyan se dekho! Pehle scene batao, phir kaun-kaun hain aur kya ho raha hai yeh explain karo."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Look at this picture carefully. Describe the setting, the characters, and what they might be saying or doing!",
                hindi = "इस तस्वीर को ध्यान से देखिए। बताएँ यह कहाँ का दृश्य है, इसमें कौन है और वे क्या कर रहे हैं!",
                hinglish = "Is picture ko dekho aur batao scene kahan ka hai, kaun hain aur kya kar rahe hain!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "This picture shows a bright, cheerful room with kids learning together. Two children are talking with big smiles while listening kindly to each other.",
                hindi = "इस तस्वीर में बच्चे साथ मिलकर सीखते हुए दिख रहे हैं। दो बच्चे मुस्कुराकर आपस में बात कर रहे हैं और ध्यान से एक-दूसरे को सुन रहे हैं।",
                hinglish = "Is picture mein kids saath mein seekh rahe hain. Woh smile karke baat kar rahe hain aur ek doosre ko listen kar rahe hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Where is the scene?  2. Who is there?  3. What action or feeling do you notice?",
                    hindi = "1. यह कहाँ का दृश्य है?  2. कौन दिख रहा है?  3. क्या हो रहा है?",
                    hinglish = "1. Scene kahan hai?  2. Kaun hai?  3. Kya action ho raha hai?"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "If you could add one speech bubble to this picture, what would they say?",
                    hindi = "अगर इस तस्वीर के बच्चे कुछ कह रहे होते, तो वे क्या बोलते?",
                    hinglish = "Is picture mein kids ek doosre se kya bol rahe honge?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Give a 4–5 sentence picture description covering setting, people, colours, and action!",
                hindi = "तस्वीर देखकर जगह, लोग, रंग और क्या हो रहा है — इन सब पर 4–5 वाक्य बोलें!",
                hinglish = "Picture dekhkar setting, people, colours aur action par 4–5 clear sentences bolo!"
            ),
            speakingStructureSteps = listOf("Big scene", "Who is inside", "Action & colours", "Fun idea"),
            evaluationCriteria = listOf("Organizes scene -> details -> action clearly", "Grounded in actual picture"),
            correctiveCoachingRule = "Praise vivid observation; offer max 1–2 organization suggestions.",
            safetyNotes = listOf("Grounded in bundled safe picture illustration only."),
            parentOfflineActivity = "Week 2 Challenge: Pick any comic strip or newspaper photo at home and describe it in 4 sentences.",
            nonMasteryRule = "Week 2 showcase logs practice participation, not automatic mastery.",
            pictureDrawableKey = "young_classroom_park",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 3: Expressing Opinions and Experiences ====================
        FoundationLesson(
            lessonId = "YS-11",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            lessonNumberInWeek = 1,
            weekTitle = "Expressing Opinions and Experiences",
            weekTitleHindi = "मेरी राय और अनुभव",
            title = "Expressing My Likes and Dislikes",
            titleHindi = "मेरी पसंद और नापसंद",
            objective = "State both a like and a dislike respectfully in full sentences",
            targetSkillDomain = SkillDomainId.S06_THINKING,
            targetSkillLabel = "Balanced Preferences",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Sharing both what we enjoy and what we prefer less helps us express balanced thoughts clearly!",
                hindi = "हमें क्या पसंद है और क्या कम पसंद है — दोनों को सम्मान के साथ कहना साफ बातचीत की निशानी है!",
                hinglish = "Humein kya pasand hai aur kya kam pasand — dono calmly aur clearly bolna achhi skill hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Share one activity or food you really enjoy and one thing you prefer to skip, politely!",
                hindi = "एक ऐसी चीज़ या गतिविधि बताएँ जो आपको बहुत पसंद है और एक जो आपको कम पसंद है!",
                hinglish = "Ek cheez jo aapko bahut pasand hai aur ek jo kam pasand hai — dono politely share karo!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I really enjoy playing badminton in the evening, though I don't like waking up very early in winter.",
                hindi = "मुझे शाम को बैडमिंटन खेलना बहुत पसंद है, लेकिन सर्दियों में बहुत सुबह उठना कम पसंद है।",
                hinglish = "Mujhe evening mein badminton khelna pasand hai, par winter mein bahut subah uthna kam pasand hai."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. I really like...  2. On the other hand, I prefer not to...",
                    hindi = "1. मुझे बहुत पसंद है...  2. दूसरी तरफ़ मुझे कम पसंद है...",
                    hinglish = "1. Mujhe bahut pasand hai...  2. Par mujhe kam pasand hai..."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "How can we talk about dislikes respectfully without hurting anyone's feelings?",
                    hindi = "बिना किसी को बुरा लगाए अपनी नापसंद कैसे बताई जा सकती है?",
                    hinglish = "Bina kisi ko hurt kiye hum apni dislike politely kaise bol sakte hain?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Speak 3–4 sentences sharing one clear like and one polite dislike.",
                hindi = "अपनी एक पसंद और एक शालीन नापसंद पर 3–4 साफ़ वाक्य बोलें।",
                hinglish = "Ek like aur ek polite dislike par 3–4 clear sentences bolo."
            ),
            speakingStructureSteps = listOf("One strong like", "Connecting word (but/par)", "One polite dislike"),
            evaluationCriteria = listOf("Contrasts like and dislike politely", "Uses linking word such as 'but / however / पर / लेकिन'"),
            correctiveCoachingRule = "Model gentle contrast words ('but / लेकिन') if two sentences feel disconnected.",
            safetyNotes = listOf("Keep choices everyday and safe."),
            parentOfflineActivity = "Discuss two weekend options at home by sharing what you like and what you'd rather skip politely.",
            nonMasteryRule = "Completion tracks practice only."
        ),
        FoundationLesson(
            lessonId = "YS-12",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            lessonNumberInWeek = 2,
            weekTitle = "Expressing Opinions and Experiences",
            weekTitleHindi = "मेरी राय और अनुभव",
            title = "Giving Reasons",
            titleHindi = "कारण बताना",
            objective = "Support an opinion using 'because / क्योंकि' with one clear example",
            targetSkillDomain = SkillDomainId.S09_PERSUASION,
            targetSkillLabel = "Opinion + Reason",
            estimatedMinutes = 12,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "'Because' is a superpower word! An opinion feels much stronger when you add 'because' and a short example.",
                hindi = "'क्योंकि' एक जादुई शब्द है! जब आप अपनी बात के साथ कारण और उदाहरण जोड़ते हैं, तो बात ज़्यादा साफ़ समझ आती है।",
                hinglish = "'Because / Kyunki' ek superpower word hai! Opinion ke saath reason aur example add karne se baat strong banti hai."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Pick one: Do you prefer rainy days or sunny days, or storybooks vs. cartoons? Give your reason with 'because'!",
                hindi = "चुनें: आपको बारिश का दिन ज़्यादा पसंद है या धूप वाला? या कहानी की किताब बनाम कार्टून? 'क्योंकि' जोड़कर कारण बताएँ!",
                hinglish = "Choose karo: Rainy days vs sunny days, ya storybooks vs cartoons? 'Because / kyunki' ke saath reason batao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I prefer rainy days because the weather becomes cool and we can sail paper boats in puddles.",
                hindi = "मुझे बारिश का दिन ज़्यादा पसंद है क्योंकि मौसम ठंडा हो जाता है और हम कागज़ की नाव चला सकते हैं।",
                hinglish = "Mujhe rainy days pasand hain kyunki weather cool ho jaata hai aur hum paper boats chala sakte hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. My choice is...  2. Because...  3. For example...",
                    hindi = "1. मेरी पसंद है...  2. क्योंकि...  3. जैसे...",
                    hinglish = "1. Meri choice hai...  2. Kyunki...  3. Jaise..."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Can you add one second reason or tiny example?",
                    hindi = "क्या आप एक और छोटा उदाहरण जोड़ सकते हैं?",
                    hinglish = "Kya aap ek aur chhota example add kar sakte ho?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "State an opinion and defend it clearly using 'because' plus a real example!",
                hindi = "अपनी एक राय बताएँ और 'क्योंकि' तथा एक उदाहरण के साथ कारण समझाएँ!",
                hinglish = "Apna ek opinion batao aur 'because / kyunki' + ek example ke saath samjhao!"
            ),
            speakingStructureSteps = listOf("My opinion", "Because / क्योंकि", "Example"),
            evaluationCriteria = listOf("States opinion", "Gives relevant causal reason + example"),
            correctiveCoachingRule = "Focus specifically on whether the child supported their opinion with a reason; give 1–2 concise suggestions max.",
            safetyNotes = listOf("Keep debate topics fun and age-safe (seasons, books, games, snacks)."),
            parentOfflineActivity = "During family time, answer 'Which fruit is best — and why?' using 'because'.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-13",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            lessonNumberInWeek = 3,
            weekTitle = "Expressing Opinions and Experiences",
            weekTitleHindi = "मेरी राय और अनुभव",
            title = "Sharing Personal Experiences",
            titleHindi = "अपना अनुभव साझा करना",
            objective = "Recount a memorable moment with Beginning, Middle, and Ending",
            targetSkillDomain = SkillDomainId.S05_STORYTELLING,
            targetSkillLabel = "Personal Story",
            estimatedMinutes = 13,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Real-life moments make wonderful mini stories when you share the Beginning, Middle, and Ending!",
                hindi = "हमारे असली अनुभव तब मज़ेदार कहानी बन जाते हैं जब हम उन्हें शुरुआत, बीच और अंत में सुनाते हैं!",
                hinglish = "Real-life experiences mast mini story ban jaate hain jab hum Beginning, Middle aur Ending mein batate hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell me a short story about a fun day, a small surprise, or learning something new for the first time!",
                hindi = "किसी मज़ेदार दिन, छोटे से सरप्राइज़ या पहली बार कुछ नया सीखने का अनुभव सुनाएँ!",
                hinglish = "Kisi fun day, chhote surprise, ya pehli baar kuch seekhne ki chhoti story sunao!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Last month I tried riding a bicycle without support wheels. At first I wobbled and felt nervous, but I kept pedalling. Finally I rode across the whole park and cheered!",
                hindi = "पिछले महीने मैंने बिना सहारे वाली साइकिल चलानी सीखी। शुरू में मुझे थोड़ा डर लगा, पर मैंने कोशिश जारी रखी। आख़िर में मैं पूरे रास्ते चला सका और बहुत खुश हुआ!",
                hinglish = "Last month maine bina support wheels ke bicycle chalani seekhi. Start mein thoda nervous laga, par maine try kiya aur finally main poora park ride kar paaya!"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Beginning (When/Where) -> Middle (What happened) -> Ending (How it finished)",
                    hindi = "शुरुआत (कब/कहाँ) -> बीच (क्या हुआ) -> अंत (कैसे पूरा हुआ)",
                    hinglish = "Beginning -> Middle (Kya hua) -> Ending"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "What was the most exciting moment in the middle of your story?",
                    hindi = "आपकी कहानी के बीच का सबसे रोमांचक पल कौन-सा था?",
                    hinglish = "Aapki story ke middle ka sabse exciting moment kya tha?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Tell a short real-life experience from start to finish in 4–5 clear sentences!",
                hindi = "अपना कोई अनुभव शुरुआत से अंत तक 4–5 साफ़ वाक्यों में सुनाएँ!",
                hinglish = "Apna ek real-life experience Beginning se Ending tak 4–5 clear sentences mein sunao!"
            ),
            speakingStructureSteps = listOf("Beginning", "Middle moment", "Ending"),
            evaluationCriteria = listOf("Clear 3-part narrative arc", "Coherent sequence of events"),
            correctiveCoachingRule = "Never interrupt pauses during recall; if ending feels abrupt, gently ask 'How did it end?'",
            safetyNotes = listOf("Safe everyday moments; no personal addresses or hospital/crisis probing."),
            parentOfflineActivity = "Share a 1-minute story from your week at the dinner table using Beginning, Middle, Ending.",
            nonMasteryRule = "Completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-14",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            lessonNumberInWeek = 4,
            weekTitle = "Expressing Opinions and Experiences",
            weekTitleHindi = "मेरी राय और अनुभव",
            title = "Talking About Feelings and Experiences",
            titleHindi = "भावनाओं और अनुभवों पर बात",
            objective = "Connect a feeling word (proud, surprised, calm, nervous-then-brave) to an everyday event",
            targetSkillDomain = SkillDomainId.S04_AUDIENCE_CONNECTION,
            targetSkillLabel = "Feelings & Reflection",
            estimatedMinutes = 12,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Adding how you felt — like excited, proud, surprised, or calm — makes your story relatable to listeners!",
                hindi = "कहानी में यह जोड़ने से कि आपको कैसा लगा — जैसे खुश, हैरान या शांत — सुनने वाले आपसे जुड़ पाते हैं!",
                hinglish = "Story mein feeling add karne se — jaise proud, surprised ya calm — listeners aapki baat se connect karte hain!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Tell about a time you felt proud, surprised, or excited while learning or helping!",
                hindi = "किसी ऐसे समय के बारे में बताएँ जब आपको कुछ नया सीखकर या मदद करके गर्व या खुशी महसूस हुई!",
                hinglish = "Ek aisa moment batao jab aapko kuch seekhkar ya help karke proud ya excited feel hua!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I felt proud when I baked simple biscuits with my mother. When they came out golden, everyone smiled and enjoyed them.",
                hindi = "जब मैंने मम्मी के साथ बिस्किट बनाने में मदद की, तो मुझे बहुत खुशी और गर्व महसूस हुआ। जब वे तैयार हुए तो सबने मुस्कुराकर खाए।",
                hinglish = "Mujhe bahut proud feel hua jab maine mummy ke saath biscuits bake karne mein help ki. Jab woh ready hue toh sabne smile kiya."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. What happened  2. How I felt  3. What I learned or noticed",
                    hindi = "1. क्या हुआ  2. कैसा महसूस हुआ  3. क्या अच्छा लगा",
                    hinglish = "1. Kya hua  2. Kaisa feel hua  3. Kya seekha"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Did your feeling change from the start to the end of that moment?",
                    hindi = "क्या शुरू से अंत तक आपकी भावना थोड़ी बदली?",
                    hinglish = "Kya start se end tak aapki feeling change hui?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Share one experience and clearly explain the feeling connected to it in 3–4 sentences!",
                hindi = "अपना एक अनुभव और उससे जुड़ी भावना 3–4 साफ़ वाक्यों में बताएँ!",
                hinglish = "Ek experience aur uski feeling ko 3–4 sentences mein clearly explain karo!"
            ),
            speakingStructureSteps = listOf("The event", "Feeling word", "Why / Outcome"),
            evaluationCriteria = listOf("Connects an emotion word naturally to an event", "Clear respectful tone"),
            correctiveCoachingRule = "Do NOT psychologise or diagnose the child's personality; respond only to the spoken example.",
            safetyNotes = listOf("SENSITIVE-TOPIC RULE: Keep focus on everyday learning/proud/excited moments; never act as a therapist or counsellor; escalate to trusted adult if distress appears."),
            parentOfflineActivity = "Name one thing that made you feel proud or calm this week with a parent.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-15",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 3,
            lessonNumberInWeek = 5,
            weekTitle = "Expressing Opinions and Experiences",
            weekTitleHindi = "मेरी राय और अनुभव",
            title = "My Favourite Thing – Extended Speaking",
            titleHindi = "मेरी सबसे पसंदीदा चीज़ – विस्तार से बोलें",
            objective = "Speak for 30–45 seconds in a mini Show & Tell on a favourite item, hobby, or book",
            targetSkillDomain = SkillDomainId.S08_PUBLIC_SPEAKING,
            targetSkillLabel = "Extended Show & Tell",
            estimatedMinutes = 14,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Today is Show & Tell! Speak smoothly in 4 connected parts: What it is, Features, A memory, and Why you recommend it.",
                hindi = "आज है 'देखो और बताओ' का दिन! 4 हिस्सों में बोलें: यह क्या है, इसकी खास बातें, एक यादगार पल, और यह क्यों पसंद है।",
                hinglish = "Aaj Show & Tell day hai! 4 parts mein smoothly bolo: Kya hai, Features, Ek memory, aur Kyun favourite hai."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Present your favourite thing (a book, sport, toy, or craft) for 30–45 seconds as a mini Show & Tell!",
                hindi = "अपनी किसी पसंदीदा चीज़ (किताब, खेल, खिलौना या कला) पर 30–45 सेकंड की छोटी प्रस्तुति दें!",
                hinglish = "Apni kisi favourite cheez par 30–45 seconds ka mini Show & Tell present karo!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Today I want to tell you about my magnifying glass. It has a black handle and a thick clear lens. Last Sunday I used it to watch tiny ants carry crumbs in our garden. I love it because small things look like a whole new world!",
                hindi = "आज मैं अपने आवर्धक लेंस के बारे में बताऊँगा। इसका काला हैंडल और साफ़ काँच है। पिछले रविवार मैंने इससे बगीचे में छोटी चींटियों को ध्यान से देखा। मुझे यह बहुत पसंद है क्योंकि छोटी चीज़ें भी बड़ी और अनोखी दिखती हैं!",
                hinglish = "Aaj main apne magnifying glass ke baare mein bataunga. Iska black handle aur clear lens hai. Sunday ko maine garden mein chhoti ants dekhi. Yeh mera favourite hai kyunki chhoti cheezein ek nayi world jaisi dikhti hain!"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Introduce item  2. Two details  3. One short memory  4. Strong closing line",
                    hindi = "1. चीज़ का नाम  2. दो खास बातें  3. एक छोटी याद  4. सुंदर समापन",
                    hinglish = "1. Item intro  2. Two details  3. Ek memory  4. Strong closing"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "If a friend asked one question about your favourite thing, what would they ask?",
                    hindi = "अगर कोई दोस्त इसके बारे में एक सवाल पूछे, तो वह क्या पूछ सकता है?",
                    hinglish = "Agar koi friend iske baare mein ek question poochhe toh woh kya poochega?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Deliver your 30–45 second Show & Tell smoothly with clear pauses!",
                hindi = "साफ़ विराम और आत्मविश्वास के साथ 30–45 सेकंड की प्रस्तुति दें!",
                hinglish = "Clear pauses ke saath apna 30–45 second Show & Tell deliver karo!"
            ),
            speakingStructureSteps = listOf("Introduce it", "2 clear details", "1 memory", "Closing line"),
            evaluationCriteria = listOf("Sustains 4+ connected sentences", "Clear structure & smooth pacing"),
            correctiveCoachingRule = "Do not interrupt long pauses unless child stalls; give max 2 specific structure/delivery tips.",
            safetyNotes = listOf("Everyday favourite items only."),
            parentOfflineActivity = "Week 3 Showcase: Hold the object and present your 4-part Show & Tell to your family!",
            nonMasteryRule = "Extended speaking practice builds evidence, never automatic mastery.",
            isWeeklyReviewOrShowcase = true
        ),

        // ==================== WEEK 4: Questions and Conversation ====================
        FoundationLesson(
            lessonId = "YS-16",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            lessonNumberInWeek = 1,
            weekTitle = "Questions and Conversation",
            weekTitleHindi = "सवाल-जवाब और बातचीत",
            title = "Listening Carefully and Understanding",
            titleHindi = "ध्यान से सुनना और समझना",
            objective = "Listen to a short 2–3 sentence passage and answer comprehension questions in complete sentences",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Listening & Recall",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Good conversation begins with careful listening! Listen to the short story about Rohan and spot Who, Where, and What.",
                hindi = "अच्छी बातचीत ध्यान से सुनने से शुरू होती है! रोहन की छोटी-सी बात सुनें और जानें कि कौन, कहाँ और क्या हुआ।",
                hinglish = "Achhi conversation dhyan se sunne se start hoti hai! Rohan ki short story suno aur Who, Where, What notice karo."
            ),
            listeningPassage = TrilingualPromptSet(
                english = "Rohan went to the park. He played football with his friends.",
                hindi = "रोहन बगीचे में गया। उसने अपने दोस्तों के साथ फुटबॉल खेली।",
                hinglish = "Rohan park gaya. Usne apne friends ke saath football khela."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Listen carefully: 'Rohan went to the park. He played football with his friends.' Where did Rohan go, and what did he play?",
                hindi = "ध्यान से सुनें: 'रोहन बगीचे में गया। उसने अपने दोस्तों के साथ फुटबॉल खेली।' रोहन कहाँ गया और उसने क्या खेला?",
                hinglish = "Dhyan se suno: 'Rohan park gaya. Usne friends ke saath football khela.' Rohan kahan gaya aur kya khela?"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Rohan went to the park and played football with his friends.",
                hindi = "रोहन बगीचे में गया और उसने दोस्तों के साथ फुटबॉल खेली।",
                hinglish = "Rohan park gaya aur usne friends ke saath football khela."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Answer both parts in a full sentence: Where + What he played.",
                    hindi = "पूरे वाक्य में जवाब दें: वह कहाँ गया और क्या खेला।",
                    hinglish = "Full sentence mein answer do: Kahan gaya aur kya khela."
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Who did Rohan play with, and how do you think he felt after the match?",
                    hindi = "रोहन ने किसके साथ खेला, और खेल के बाद उसे कैसा लगा होगा?",
                    hinglish = "Rohan ne kiske saath khela, aur match ke baad kaisa feel hua hoga?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Hear the passage using Hear Model and answer in 2 complete sentences without one-word replies!",
                hindi = "छोटा अनुच्छेद सुनें और 2 पूरे वाक्यों में जवाब दें!",
                hinglish = "Passage sunkar 2 complete sentences mein answer do!"
            ),
            speakingStructureSteps = listOf("Listen carefully", "Spot Who/Where/What", "Answer in full sentence"),
            evaluationCriteria = listOf("Recalls passage facts accurately", "Answers in complete sentences"),
            correctiveCoachingRule = "Never scold if a detail is missed; replay/repeat the passage once calmly.",
            safetyNotes = listOf("Fictional passage only."),
            parentOfflineActivity = "Read 2 short sentences from any storybook and ask 2 quick questions about Who and What.",
            nonMasteryRule = "Completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-17",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            lessonNumberInWeek = 2,
            weekTitle = "Questions and Conversation",
            weekTitleHindi = "सवाल-जवाब और बातचीत",
            title = "Asking Good Questions",
            titleHindi = "अच्छे सवाल पूछना",
            objective = "Ask clear, friendly 'What, Why, How' questions in conversation",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Asking Questions",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Curious questions keep conversations going! Words like What, Why, and How invite fun stories from others.",
                hindi = "अच्छे सवाल बातचीत को आगे बढ़ाते हैं! 'क्या', 'क्यों' और 'कैसे' वाले सवाल से सामने वाला मज़े से जवाब देता है।",
                hinglish = "Curious questions conversation ko interesting banate hain! What, Why aur How se ache questions bante hain."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Suppose someone tells you 'I love baking!' Ask 2 friendly questions using What, Why, or How!",
                hindi = "मान लीजिए कोई कहे 'मुझे बेकिंग करना पसंद है!' आप 'क्या, क्यों या कैसे' से कौन-से 2 अच्छे सवाल पूछेंगे?",
                hinglish = "Suppose koi bole 'Mujhe baking pasand hai!' Aap What, Why ya How se 2 friendly questions poochho!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "What do you enjoy baking most? How did you learn to make it?",
                hindi = "आपको सबसे ज़्यादा क्या बनाना पसंद है? आपने यह बनाना कैसे सीखा?",
                hinglish = "Aapko sabse zyada kya bake karna pasand hai? Aapne yeh kaise seekha?"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Try starting with: 'What...', 'Why...', or 'How...'",
                    hindi = "शुरू करें: 'क्या...', 'क्यों...' या 'कैसे...'",
                    hinglish = "Start karo: 'What...', 'Why...', ya 'How...'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Can you ask one question about your partner's favourite sport or book too?",
                    hindi = "क्या आप किसी के पसंदीदा खेल या किताब के बारे में भी एक सवाल पूछ सकते हैं?",
                    hinglish = "Kisi ke favourite sport ya book ke baare mein ek question poochh sakte ho?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Think of a topic (rain, cricket, cooking) and ask 2 clear, polite questions out loud!",
                hindi = "किसी एक विषय (बारिश, क्रिकेट, खाना बनाना) पर 2 अच्छे और विनम्र सवाल पूछें!",
                hinglish = "Kisi topic par 2 clear, polite questions loud poochho!"
            ),
            speakingStructureSteps = listOf("Choose What / Why / How", "Make question clear", "Polite rising tone"),
            evaluationCriteria = listOf("Forms 2 coherent questions", "Uses safe friendly curiosity"),
            correctiveCoachingRule = "Ensure questions stay friendly and never ask personal address/phone info.",
            safetyNotes = listOf("Practise curiosity without personal data questions."),
            parentOfflineActivity = "Be a mini-reporter tonight and ask a parent 2 curious questions about their favourite childhood game.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-18",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            lessonNumberInWeek = 3,
            weekTitle = "Questions and Conversation",
            weekTitleHindi = "सवाल-जवाब और बातचीत",
            title = "Giving Complete Answers",
            titleHindi = "पूरे वाक्य में जवाब देना",
            objective = "Turn one-word answers into clear complete sentences using part of the question",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            targetSkillLabel = "Complete Sentences",
            estimatedMinutes = 11,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Instead of just saying 'Cricket' or 'Blue', turning the question into a complete sentence makes you sound confident and clear!",
                hindi = "केवल 'क्रिकेट' या 'नीला' कहने की जगह पूरा वाक्य बोलने से आपकी बात ज़्यादा साफ़ और असरदार लगती है!",
                hinglish = "Sirf 'Cricket' ya 'Blue' bolne ke badle complete sentence bolne se baat bahut clear lagti hai!"
            ),
            coachOpening = TrilingualPromptSet(
                english = "Answer this in a full sentence: 'Which season do you enjoy most, and what do you like about it?'",
                hindi = "पूरे वाक्य में जवाब दें: 'आपको कौन-सा मौसम सबसे अच्छा लगता है और उसमें क्या पसंद है?'",
                hinglish = "Complete sentence mein answer do: 'Kaun-sa season aapko sabse pasand hai aur usmein kya achha lagta hai?'"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "I enjoy the monsoon season most because the rain cools the air and trees look fresh and green.",
                hindi = "मुझे बरसात का मौसम सबसे अच्छा लगता है क्योंकि बारिश से मौसम ठंडा हो जाता है और पेड़ हरे-भरे दिखते हैं।",
                hinglish = "Mujhe monsoon season sabse zyada pasand hai kyunki baarish se weather cool hota hai aur trees fresh dikhte hain."
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "Turn Question -> Sentence: 'Which season...?' -> 'The season I enjoy most is...'",
                    hindi = "सवाल से वाक्य बनाएँ: 'मुझे ___ मौसम सबसे अच्छा लगता है क्योंकि...'",
                    hinglish = "Question se sentence banao: 'Mujhe ___ season pasand hai kyunki...'"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Try one quick answer again: 'What subject or activity do you enjoy at school/home?'",
                    hindi = "एक और पूरा जवाब दें: 'पढ़ाई या खेल में आपको क्या सबसे अच्छा लगता है?'",
                    hinglish = "Ek aur complete answer do: 'Padhai ya play mein aapko kya sabse achha lagta hai?'"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Answer two questions using complete sentences — zero one-word replies!",
                hindi = "दो सवालों के जवाब पूरे वाक्यों में बोलें — केवल एक शब्द नहीं!",
                hinglish = "Do questions ke answers full sentences mein do — one-word answer nahi!"
            ),
            speakingStructureSteps = listOf("Borrow words from question", "Add your answer", "Add 1 short reason"),
            evaluationCriteria = listOf("Produces complete subject+verb sentences", "Avoids bare 1-word replies"),
            correctiveCoachingRule = "If child gives a short phrase, appreciate the idea first and gently show the complete-sentence upgrade.",
            safetyNotes = listOf("Accept Indian English and Hinglish sentence patterns naturally."),
            parentOfflineActivity = "Play the 'Full Sentence Challenge' for 3 dinner questions tonight.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-19",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            lessonNumberInWeek = 4,
            weekTitle = "Questions and Conversation",
            weekTitleHindi = "सवाल-जवाब और बातचीत",
            title = "Follow-up Questions and Conversation",
            titleHindi = "बातचीत को आगे बढ़ाना",
            objective = "Reply to a statement and add a relevant follow-up question (2–3 turn flow)",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Turn-Taking Flow",
            estimatedMinutes = 12,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Conversation is like passing a ball! Hear your partner's idea, react warmly, and pass back one related follow-up question.",
                hindi = "बातचीत गेंद पास करने जैसी है! दूसरे की बात सुनें, छोटा-सा जवाब दें और उसी से जुड़ा एक अगला सवाल पूछें।",
                hinglish = "Conversation pass-the-ball jaisi hoti hai! Pehle react karo, phir usi topic par ek follow-up question poochho."
            ),
            coachOpening = TrilingualPromptSet(
                english = "I'll say: 'Yesterday I planted a small tulsi plant in a pot!' React warmly and ask me one follow-up question!",
                hindi = "मैं कहता हूँ: 'कल मैंने गमले में एक छोटा तुलसी का पौधा लगाया!' इस पर मुस्कुराकर प्रतिक्रिया दें और एक अगला सवाल पूछें!",
                hinglish = "Main kehta hoon: 'Kal maine pot mein ek chhota tulsi plant lagaya!' React karo aur ek follow-up question poochho!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "That sounds lovely! Where did you keep the pot so it gets sunlight?",
                hindi = "यह तो बहुत अच्छा है! आपने गमले को धूप वाली जगह पर कहाँ रखा?",
                hinglish = "That sounds lovely! Aapne pot ko sunlight ke liye kahan rakha?"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Warm reaction ('That's cool!')  2. Related follow-up question ('How...? / What...?')",
                    hindi = "1. अच्छी प्रतिक्रिया ('वाह, बढ़िया!')  2. उसी बात से जुड़ा सवाल",
                    hinglish = "1. Warm reaction ('Nice!')  2. Usi topic par ek question"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Now share one thing from your day and let's pass the conversation ball once more!",
                    hindi = "अब अपने दिन की एक बात बताएँ ताकि हम बातचीत को आगे बढ़ा सकें!",
                    hinglish = "Ab apne din ki ek baat share karo taaki conversation ball aage pass ho!"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Respond warmly to a partner's news AND ask a connected follow-up question!",
                hindi = "किसी की बात पर अच्छी प्रतिक्रिया देकर उससे जुड़ा एक सवाल पूछें!",
                hinglish = "Partner ki baat par react karke ek connected follow-up question poochho!"
            ),
            speakingStructureSteps = listOf("Listen", "Warm reaction", "Follow-up question"),
            evaluationCriteria = listOf("Acknowledges what was said", "Asks a relevant follow-up question"),
            correctiveCoachingRule = "Reward on-topic follow-up questions; give 1 tip max if follow-up jumps to an unrelated topic.",
            safetyNotes = listOf("Keep role cues transparent; AI is a practice helper, not a real friend."),
            parentOfflineActivity = "When someone shares news at home today, practise giving 1 reaction + 1 follow-up question.",
            nonMasteryRule = "Lesson completion is practice only."
        ),
        FoundationLesson(
            lessonId = "YS-20",
            academyStage = CurriculumStage.YOUNG_STORYTELLERS,
            weekNumber = 4,
            lessonNumberInWeek = 5,
            weekTitle = "Questions and Conversation",
            weekTitleHindi = "सवाल-जवाब और बातचीत",
            title = "My Conversation Challenge",
            titleHindi = "मेरा बातचीत चैलेंज",
            objective = "Review Weeks 1–4 skills: introduce self briefly, share a reason, listen, and hold a calm 2–3 turn conversation",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            targetSkillLabel = "Week 4 Review Chat",
            estimatedMinutes = 15,
            demonstrationOrIntro = TrilingualPromptSet(
                english = "Week 4 Challenge! Combine everything from Weeks 1–4: a clear intro, one descriptive reason, careful listening, complete answers, and a friendly question.",
                hindi = "चौथे सप्ताह का अभ्यास! अब तक सीखी बातें जोड़ें: साफ़ परिचय, एक कारण, ध्यान से सुनना, पूरा जवाब और एक प्यारा सवाल।",
                hinglish = "Week 4 Challenge! Weeks 1–4 ke saare skills use karo: clear intro, reason, careful listening, full answer aur ek question."
            ),
            coachOpening = TrilingualPromptSet(
                english = "Let's have a mini conversation! Introduce yourself in 2 lines, share a favourite thing with a reason, and ask me one safe question!",
                hindi = "चलिए छोटी बातचीत करें! 2 वाक्यों में परिचय दें, कारण सहित अपनी एक पसंद बताएँ और एक अच्छा सवाल पूछें!",
                hinglish = "Chalo mini conversation karein! 2 lines mein intro do, reason ke saath favourite cheez batao aur ek question poochho!"
            ),
            listenAndRepeatModel = TrilingualPromptSet(
                english = "Hello, I am Aarav and I enjoy science stories because they explain how stars shine. What kind of stories do you read during practice?",
                hindi = "नमस्ते, मैं आरव हूँ और मुझे विज्ञान की कहानियाँ पसंद हैं क्योंकि उनसे पता चलता है कि तारे कैसे चमकते हैं। अभ्यास में आप कैसी कहानियाँ चुनते हैं?",
                hinglish = "Hello, main Aarav hoon aur mujhe science stories pasand hain kyunki unse stars ke baare mein pata chalta hai. Practice mein aap kaun si stories use karte ho?"
            ),
            guidedPracticePrompts = listOf(
                TrilingualPromptSet(
                    english = "1. Short intro  2. Favourite + because  3. Listen & answer  4. Ask one question",
                    hindi = "1. छोटा परिचय  2. पसंद + क्योंकि  3. सुनें और पूरा जवाब दें  4. एक सवाल पूछें",
                    hinglish = "1. Short intro  2. Favourite + kyunki  3. Listen & answer  4. Ek question poochho"
                )
            ),
            followUpQuestions = listOf(
                TrilingualPromptSet(
                    english = "Which speaking habit from Weeks 1–4 felt easiest for you, and which one do you want to keep practising with family?",
                    hindi = "इन 4 हफ़्तों में कौन-सी बात बोलना सबसे आसान लगा और आगे घर में क्या अभ्यास करना चाहेंगे?",
                    hinglish = "Weeks 1–4 mein kaun-sa skill sabse easy laga aur family ke saath kya practise karna chahoge?"
                )
            ),
            independentChallenge = TrilingualPromptSet(
                english = "Complete your 4-step Conversation Challenge calmly at your own pace!",
                hindi = "अपनी गति से शांति और आत्मविश्वास के साथ यह 4-कदम बातचीत पूरी करें!",
                hinglish = "Apne pace par yeh 4-step Conversation Challenge complete karo!"
            ),
            speakingStructureSteps = listOf("Brief intro", "Opinion + because", "Complete reply", "Ask 1 question"),
            evaluationCriteria = listOf("Conversational turn-taking", "Complete sentence replies", "Distinguishes Imitation/Guided/Independent honestly"),
            correctiveCoachingRule = "Week 4 review captures target speaking opportunities with max 2 encouraging suggestions; never automatically equate finishing Week 4 with full mastery.",
            safetyNotes = listOf("Transparent AI role boundary; no PII; insufficient audio returns INSUFFICIENT_EVIDENCE."),
            parentOfflineActivity = "Week 4 Family Review: Hold a 3-minute two-way conversation at home where both child and adult ask a follow-up question.",
            nonMasteryRule = "Week 4 outcomes are practice/target opportunities — NEVER auto-award mastery solely for finishing all 20 lessons.",
            isWeeklyReviewOrShowcase = true
        )
    )
}
