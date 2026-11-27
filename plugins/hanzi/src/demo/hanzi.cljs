(ns demo.hanzi
  "Examples for the Chinese characters plugin."
  (:require [clanim.core :as m :refer [defscene]]
            [clanim.plugin.hanzi :as zh]
            [clanim.plugin.hanzi-lessons :as lessons]))

(def zi (zh/data-map "目日山人木口"))

(defscene hanzi-eye
  ;; 目 began as a drawing of an eye, later stood on its end
  (play (create :pic (zh/pictogram :eye {:at [-3.2 0.2]})))
  (play (write :what (text "an eye" {:font-size 32 :at [-3.2 -2.2]})))
  (play (rotate :pic (/ pi 2)))
  (play {:run-time 1.5} (transform :pic (zh/character (zi "目") {:at [-3.2 0.2] :color :yellow})))
  (zh/write :mu (zi "目") {:at [3 0.2]})
  (play (write :pinyin (text "mù · eye" {:font-size 36 :at [3 -2.2]})))
  (wait))

(defscene hanzi-pictograms
  (for [[i [kind c meaning]] (map-indexed vector [[:sun "日" "sun · rì"] [:mountain "山" "mountain · shān"]
                                                   [:person "人" "person · rén"] [:tree "木" "tree · mù"]])]
    (let [x (+ -5.1 (* 3.4 i)) pid (keyword (str "pic" i))]
      [(play {:run-time 0.8} (create pid (zh/pictogram kind {:size 2.2 :at [x 0.8]})))
       (play {:run-time 1.2} (transform pid (zh/character (zi c) {:size 2.4 :at [x 0.8] :color :yellow}))
             (fade-in (keyword (str "m" i)) (text meaning {:font-size 26 :at [x -1.3]}) {:shift [0 -0.3]}))]))
  (wait))

;; --- 106 ready-made lessons: zh-001-ri, zh-002-yue, ... (see clanim.plugin.hanzi-lessons) ---
(def lesson-zi (zh/data-map "日月山水火木人口目耳手足心女子大小上下中天田雨云石土门马牛羊鱼鸟虫犬竹米禾瓜刀弓舟车网井册王玉贝衣巾力戈矢皿豆鼎龟象鹿虎龙燕角毛羽齿自首面舌牙骨肉血身老母夫立走见一二三川泉冰电果草飞鸡休林森明好旦灭囚从众尖看本末"))

(doseq [[i e] (map-indexed vector lessons/all)]
  (m/register! (zh/lesson-name (inc i) e)
               (m/scene (zh/lesson e lesson-zi {:number (inc i) :voice true}))))
